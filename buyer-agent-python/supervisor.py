from __future__ import annotations

import argparse
import uuid
import httpx

from inventory_client import InventoryA2AClient
from policy_agent import PolicyBudgetAgent


def extract_artifact_text(task: dict) -> str:
    artifacts = task.get("artifacts", [])
    if artifacts and artifacts[0].get("parts"):
        return str(artifacts[0]["parts"][0].get("text", ""))
    return ""


def run_order_workflow(product: str, qty: int, budget: int, base_url: str) -> None:
    context_id = f"ctx-{uuid.uuid4().hex[:8]}"
    inventory_client = InventoryA2AClient(base_url=base_url)
    policy_agent = PolicyBudgetAgent()

    try:
        print(f"\n=== Supervisor Session: {context_id} ===")

        # 1. Discover Java Inventory Agent via A2A v1.0 Agent Card
        card = inventory_client.discover_agent()
        skill_ids = [s.get("id") for s in card.get("skills", [])]
        print(f"[Discovery] Found '{card.get('name')}' v{card.get('version')} | skills: {skill_ids}")
        if "reserve-order" not in skill_ids:
            raise RuntimeError("Inventory Agent does not advertise required 'reserve-order' skill.")

        # 2. Load cross-run memory before delegating
        memory_logs = inventory_client.get_memory(product=product)
        rejected_hits = [
            m for m in memory_logs if m.get("outcome") == "REJECTED_BY_HUMAN"
        ]
        print(f"[Memory] Loaded {len(memory_logs)} past log(s) for '{product}' ({len(rejected_hits)} human rejection(s)).")

        # 3. Delegate to Worker 1 (Java Inventory Agent over A2A JSON-RPC)
        request_text = f"Check stock and reserve {qty} {product} under INR {budget}."
        print(f"[Worker 1 -> Java A2A] Sending: '{request_text}'")
        task = inventory_client.send_message(request_text, context_id=context_id)
        state = task.get("status", {}).get("state", "UNKNOWN")
        metadata = task.get("metadata", {})
        reply = extract_artifact_text(task)
        print(f"[Worker 1 <- Java A2A] state={state} | action={metadata.get('action')}")
        print(f"    {reply}")

        # 4. Direct completion path (no substitution needed)
        if state == "TASK_STATE_COMPLETED" and metadata.get("action") == "RESERVED":
            total_cost = int(metadata.get("totalCost", 0))
            inventory_client.record_memory(
                context_id=context_id,
                requested_product=product,
                requested_qty=qty,
                final_product=str(metadata.get("product", product)),
                final_qty=int(metadata.get("quantity", qty)),
                max_budget=budget,
                total_cost=total_cost,
                outcome="AUTO_RESERVED",
                summary=reply,
            )
            print("[Done] Order reserved automatically and logged to persistent memory.")
            return

        # 5. Escalation path: delegate to Worker 2 (Policy & Budget Agent)
        alternatives = metadata.get("alternatives", [])
        if not alternatives:
            inventory_client.record_memory(
                context_id=context_id,
                requested_product=product,
                requested_qty=qty,
                final_product=None,
                final_qty=0,
                max_budget=budget,
                total_cost=0,
                outcome="FAILED_NO_ALTERNATIVES",
                summary=reply,
            )
            print("[Done] No alternatives returned; outcome recorded in memory.")
            return

        print(f"[Worker 2 -> Policy] Evaluating {len(alternatives)} candidate(s) with memory rules...")
        verdict = policy_agent.evaluate_alternatives(
            requested_product=str(metadata.get("requestedProduct", product)),
            requested_qty=int(metadata.get("requestedQty", qty)),
            max_budget=budget,
            alternatives=alternatives,
            memory_logs=memory_logs,
        )

        for msg in verdict["skippedFromMemory"]:
            print(f"    [Memory Skip] {msg}")
        for msg in verdict["disqualified"]:
            print(f"    [Policy Skip] {msg}")

        selected = verdict["selected"]
        if not selected:
            summary = "No compliant substitute remains after policy checks and past human rejections."
            inventory_client.record_memory(
                context_id=context_id,
                requested_product=product,
                requested_qty=qty,
                final_product=None,
                final_qty=0,
                max_budget=budget,
                total_cost=0,
                outcome="NO_COMPLIANT_OPTION",
                summary=summary,
            )
            print(f"[Stopped] {summary} Logged to memory.")
            return

        # 6. Human-in-the-Loop (HITL) pause persisted in Hibernate
        reason = (
            f"{metadata.get('action')}: cannot fulfill {qty} x {product} within INR {budget}. "
            f"Proposing {qty} x {selected['name']} for INR {selected['totalCost']} "
            f"(budget remaining: INR {selected['budgetRemaining']})."
        )
        approval = inventory_client.create_approval(
            context_id=context_id,
            requested_product=product,
            requested_qty=qty,
            proposed_product=selected["name"],
            proposed_qty=qty,
            proposed_total=selected["totalCost"],
            max_budget=budget,
            reason=reason,
        )
        approval_id = int(approval["id"])
        print(f"\n[HITL PAUSED] Created PendingApproval #{approval_id} (status={approval['status']})")
        print(f"    Proposal: {qty} x {selected['name']} | Total: INR {selected['totalCost']} / INR {budget}")
        print(f"    Reason:   {reason}")

        choice = input("\nDecision — [A]pprove, [R]eject, or [L]eave Pending? ").strip().lower()

        if choice == "a":
            note = input("Optional approval note (Enter to skip): ").strip() or "Approved in Supervisor CLI"
            resolved = inventory_client.resolve_approval(approval_id, approve=True, note=note)
            print(f"[Resolved] Approval #{approval_id} -> {resolved['status']}")
            print(f"    {resolved.get('resolutionNote')}")
        elif choice == "r":
            note = input("Rejection reason (remembered on future runs): ").strip() or "Substitute rejected by user"
            resolved = inventory_client.resolve_approval(approval_id, approve=False, note=note)
            print(f"[Resolved] Approval #{approval_id} -> {resolved['status']}")
            print(f"    {resolved.get('resolutionNote')}")
        else:
            print(
                f"[Left Pending] Approval #{approval_id} stays PENDING in the database. "
                f"Resolve it later via POST /api/workflow/approvals/{approval_id}/resolve or the UI."
            )
    except httpx.ConnectError:
        print(f"[Error] Cannot reach Java Inventory Agent at {base_url}. Is Spring Boot running?")
    finally:
        inventory_client.close()


def main() -> None:
    parser = argparse.ArgumentParser(description="A2A Order Bridge — Python Supervisor Agent")
    parser.add_argument("--product", default="Wireless Keyboard", help="Product name to order")
    parser.add_argument("--qty", type=int, default=3, help="Requested quantity")
    parser.add_argument("--budget", type=int, default=4000, help="Max budget in INR")
    parser.add_argument("--url", default="http://localhost:8080", help="Java Inventory Agent base URL")
    args = parser.parse_args()
    run_order_workflow(args.product, args.qty, args.budget, args.url)


if __name__ == "__main__":
    main()
