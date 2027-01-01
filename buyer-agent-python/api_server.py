from __future__ import annotations

import json
import os
import uuid
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from typing import Any
from urllib.parse import urlsplit

import httpx

from inventory_client import InventoryA2AClient
from policy_agent import PolicyBudgetAgent

BASE_DIR = Path(__file__).resolve().parent
FRONTEND_FILE = BASE_DIR.parent / "frontend" / "index.html"
INVENTORY_AGENT_URL = os.getenv("INVENTORY_AGENT_URL", "http://localhost:8080")
PORT = int(os.getenv("SUPERVISOR_PORT", "3000"))
PORT = int(os.getenv("SUPERVISOR_PORT", "3000"))
HOST = os.getenv("SUPERVISOR_HOST", "127.0.0.1")



def extract_artifact_text(task: dict[str, Any]) -> str:
    artifacts = task.get("artifacts", [])
    if artifacts and artifacts[0].get("parts"):
        return str(artifacts[0]["parts"][0].get("text", ""))
    return ""


def execute_supervisor_run(product: str, qty: int, budget: int) -> dict[str, Any]:
    context_id = f"ctx-{uuid.uuid4().hex[:8]}"
    steps: list[dict[str, str]] = []
    client = InventoryA2AClient(base_url=INVENTORY_AGENT_URL)
    policy_agent = PolicyBudgetAgent()

    def add_step(tag: str, message: str, level: str = "info") -> None:
        steps.append({"tag": tag, "message": message, "level": level})

    try:
        # 1. Discover Java Inventory Agent via A2A v1.0 Agent Card
        card = client.discover_agent()
        skill_ids = [s.get("id") for s in card.get("skills", [])]
        add_step(
            "Discovery",
            f"Found '{card.get('name')}' v{card.get('version')} | skills: {', '.join(skill_ids)}",
            "discovery",
        )
        if "reserve-order" not in skill_ids:
            raise RuntimeError("Inventory Agent does not advertise required 'reserve-order' skill.")

        # 2. Load cross-run memory before delegating
        memory_logs = client.get_memory(product=product)
        rejected_count = sum(1 for m in memory_logs if m.get("outcome") == "REJECTED_BY_HUMAN")
        add_step(
            "Memory",
            f"Loaded {len(memory_logs)} past log(s) for '{product}' ({rejected_count} human rejection(s)).",
            "memory",
        )

        # 3. Delegate to Worker 1 (Java A2A JSON-RPC)
        request_text = f"Check stock and reserve {qty} {product} under INR {budget}."
        add_step("Worker 1 -> Java A2A", f"Sending: '{request_text}'", "agent")
        task = client.send_message(request_text, context_id=context_id)
        state = task.get("status", {}).get("state", "UNKNOWN")
        metadata = task.get("metadata", {})
        reply = extract_artifact_text(task)
        add_step(
            "Worker 1 <- Java A2A",
            f"state={state} | action={metadata.get('action')} | {reply}",
            "agent",
        )

        # 4. Direct completion path (no substitution needed)
        if state == "TASK_STATE_COMPLETED" and metadata.get("action") == "RESERVED":
            final_product = str(metadata.get("product", product))
            final_qty = int(metadata.get("quantity", qty))
            total_cost = int(metadata.get("totalCost", 0))
            client.record_memory(
                context_id=context_id,
                requested_product=product,
                requested_qty=qty,
                final_product=final_product,
                final_qty=final_qty,
                max_budget=budget,
                total_cost=total_cost,
                outcome="AUTO_RESERVED",
                summary=reply,
            )
            add_step("Done", f"Order auto-reserved ({final_qty} x {final_product}) and logged to memory.", "ok")
            return {
                "contextId": context_id,
                "outcome": "AUTO_RESERVED",
                "summary": reply,
                "steps": steps,
                "approval": None,
            }

        # 5. Escalation path: delegate to Worker 2 (Policy & Budget Agent)
        alternatives = metadata.get("alternatives", [])
        if not alternatives:
            client.record_memory(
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
            add_step("Stopped", "No alternatives returned; outcome logged to memory.", "err")
            return {
                "contextId": context_id,
                "outcome": "FAILED_NO_ALTERNATIVES",
                "summary": reply,
                "steps": steps,
                "approval": None,
            }

        add_step(
            "Worker 2 -> Policy",
            f"Evaluating {len(alternatives)} candidate(s) with budget and memory rules...",
            "agent",
        )
        verdict = policy_agent.evaluate_alternatives(
            requested_product=str(metadata.get("requestedProduct", product)),
            requested_qty=int(metadata.get("requestedQty", qty)),
            max_budget=budget,
            alternatives=alternatives,
            memory_logs=memory_logs,
        )

        for msg in verdict["skippedFromMemory"]:
            add_step("Memory Skip", msg, "warn")
        for msg in verdict["disqualified"]:
            add_step("Policy Skip", msg, "warn")

        selected = verdict["selected"]
        if not selected:
            summary = "No compliant substitute remains after policy checks and past human rejections."
            client.record_memory(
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
            add_step("Stopped", f"{summary} Logged to memory.", "err")
            return {
                "contextId": context_id,
                "outcome": "NO_COMPLIANT_OPTION",
                "summary": summary,
                "steps": steps,
                "approval": None,
            }

        # 6. Persist HITL pause in Hibernate (human approves/rejects in the browser)
        reason = (
            f"{metadata.get('action')}: cannot fulfill {qty} x {product} within INR {budget}. "
            f"Proposing {qty} x {selected['name']} for INR {selected['totalCost']} "
            f"(budget remaining: INR {selected['budgetRemaining']})."
        )
        approval = client.create_approval(
            context_id=context_id,
            requested_product=product,
            requested_qty=qty,
            proposed_product=selected["name"],
            proposed_qty=qty,
            proposed_total=selected["totalCost"],
            max_budget=budget,
            reason=reason,
        )
        add_step(
            "HITL Paused",
            f"Created PendingApproval #{approval['id']} for {qty} x {selected['name']} "
            f"(INR {selected['totalCost']} / INR {budget}). Review below.",
            "warn",
        )
        return {
            "contextId": context_id,
            "outcome": "PENDING_APPROVAL",
            "summary": reason,
            "steps": steps,
            "approval": approval,
        }
    finally:
        client.close()


class SupervisorHandler(BaseHTTPRequestHandler):
    def _send_cors_headers(self) -> None:
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
        self.send_header("Access-Control-Allow-Headers", "Content-Type")

    def _send_json(self, status: int, payload: dict[str, Any]) -> None:
        body = json.dumps(payload).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self._send_cors_headers()
        self.end_headers()
        self.wfile.write(body)

    def do_OPTIONS(self) -> None:
        self.send_response(204)
        self._send_cors_headers()
        self.end_headers()

    def do_GET(self) -> None:
        path = urlsplit(self.path).path

        if path == "/favicon.ico":
            self.send_response(204)
            self.end_headers()
            return

        if path == "/api/health":
            self._send_json(200, {"status": "ok", "agent": "python-supervisor"})
            return

        if path in ("/", "/index.html"):
            if not FRONTEND_FILE.exists():
                self._send_json(404, {"error": f"Dashboard not found at {FRONTEND_FILE}"})
                return
            html = FRONTEND_FILE.read_bytes()
            self.send_response(200)
            self.send_header("Content-Type", "text/html; charset=utf-8")
            self.send_header("Content-Length", str(len(html)))
            self.end_headers()
            self.wfile.write(html)
            return

        self._send_json(404, {"error": f"Not found: {path}"})

    def do_POST(self) -> None:
        path = urlsplit(self.path).path
        if path != "/api/run":
            self._send_json(404, {"error": f"Not found: {path}"})
            return

        try:
            length = int(self.headers.get("Content-Length", "0"))
            raw = self.rfile.read(length) if length > 0 else b"{}"
            data = json.loads(raw.decode("utf-8"))

            product = str(data.get("product", "")).strip()
            qty = int(data.get("qty", 0))
            budget = int(data.get("budget", 0))

            if not product:
                raise ValueError("Product name is required.")
            if qty <= 0:
                raise ValueError("Quantity must be greater than 0.")
            if budget <= 0:
                raise ValueError("Budget must be greater than 0.")
        except (ValueError, TypeError, json.JSONDecodeError) as exc:
            self._send_json(400, {"error": str(exc)})
            return

        try:
            result = execute_supervisor_run(product, qty, budget)
            self._send_json(200, result)
        except httpx.ConnectError:
            self._send_json(
                503,
                {"error": f"Cannot reach Java Inventory Agent at {INVENTORY_AGENT_URL}. Is Spring Boot running?"},
            )
        except httpx.HTTPStatusError as exc:
            self._send_json(502, {"error": f"Java backend returned HTTP {exc.response.status_code}."})
        except RuntimeError as exc:
            self._send_json(500, {"error": str(exc)})

    def log_message(self, format: str, *args: Any) -> None:
        print(f"[Supervisor API] {self.address_string()} - {format % args}")


def main() -> None:
    server = ThreadingHTTPServer((HOST, PORT), SupervisorHandler)
    print(f"A2A Order Bridge UI + Supervisor API running at http://localhost:{PORT}")
    print(f"Connected to Java Inventory Agent at {INVENTORY_AGENT_URL}")
    print("Press Ctrl + C to stop.")
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("\nShutting down Supervisor API...")
    finally:
        server.server_close()


if __name__ == "__main__":
    main()
