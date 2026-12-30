from __future__ import annotations

import uuid
from typing import Any
import httpx


class InventoryA2AClient:
    """Client for the Java Spring Boot Inventory Agent (A2A v1.0 + Workflow APIs)."""

    def __init__(self, base_url: str = "http://localhost:8080", timeout: float = 10.0) -> None:
        self.base_url = base_url.rstrip("/")
        self.client = httpx.Client(base_url=self.base_url, timeout=timeout)

    def discover_agent(self) -> dict[str, Any]:
        response = self.client.get("/.well-known/agent-card.json")
        response.raise_for_status()
        return response.json()

    def send_message(self, text: str, context_id: str) -> dict[str, Any]:
        payload = {
            "jsonrpc": "2.0",
            "id": f"req-{uuid.uuid4().hex[:8]}",
            "method": "SendMessage",
            "params": {
                "message": {
                    "messageId": f"msg-{uuid.uuid4().hex[:8]}",
                    "contextId": context_id,
                    "role": "ROLE_USER",
                    "parts": [{"text": text}],
                }
            },
        }
        response = self.client.post(
            "/",
            headers={"A2A-Version": "1.0"},
            json=payload,
        )
        response.raise_for_status()
        body = response.json()
        if "error" in body:
            raise RuntimeError(f"A2A RPC error {body['error'].get('code')}: {body['error'].get('message')}")
        return body["result"]["task"]

    def get_memory(self, product: str | None = None, context_id: str | None = None) -> list[dict[str, Any]]:
        params: dict[str, str] = {}
        if product:
            params["product"] = product
        if context_id:
            params["contextId"] = context_id
        response = self.client.get("/api/workflow/memory", params=params)
        response.raise_for_status()
        return response.json()

    def record_memory(
        self,
        context_id: str,
        requested_product: str,
        requested_qty: int,
        final_product: str | None,
        final_qty: int,
        max_budget: int,
        total_cost: int,
        outcome: str,
        summary: str,
    ) -> dict[str, Any]:
        payload = {
            "contextId": context_id,
            "requestedProduct": requested_product,
            "requestedQty": requested_qty,
            "finalProduct": final_product,
            "finalQty": final_qty,
            "maxBudget": max_budget,
            "totalCost": total_cost,
            "outcome": outcome,
            "summary": summary,
        }
        response = self.client.post("/api/workflow/memory", json=payload)
        response.raise_for_status()
        return response.json()

    def create_approval(
        self,
        context_id: str,
        requested_product: str,
        requested_qty: int,
        proposed_product: str,
        proposed_qty: int,
        proposed_total: int,
        max_budget: int,
        reason: str,
    ) -> dict[str, Any]:
        payload = {
            "contextId": context_id,
            "requestedProduct": requested_product,
            "requestedQty": requested_qty,
            "proposedProduct": proposed_product,
            "proposedQty": proposed_qty,
            "proposedTotal": proposed_total,
            "maxBudget": max_budget,
            "reason": reason,
        }
        response = self.client.post("/api/workflow/approvals", json=payload)
        response.raise_for_status()
        return response.json()

    def resolve_approval(self, approval_id: int, approve: bool, note: str = "") -> dict[str, Any]:
        params = {"approve": str(approve).lower(), "note": note}
        response = self.client.post(f"/api/workflow/approvals/{approval_id}/resolve", params=params)
        response.raise_for_status()
        return response.json()

    def close(self) -> None:
        self.client.close()
