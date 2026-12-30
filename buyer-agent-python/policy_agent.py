from __future__ import annotations

from typing import Any


class PolicyBudgetAgent:
    """Specialist Agent #2: evaluates substitutes against stock, budget, and past human rejections."""

    name = "Policy & Budget Validator Agent"

    def evaluate_alternatives(
        self,
        requested_product: str,
        requested_qty: int,
        max_budget: int,
        alternatives: list[dict[str, Any]],
        memory_logs: list[dict[str, Any]],
    ) -> dict[str, Any]:
        rejected_before: set[str] = set()
        for entry in memory_logs:
            if (
                entry.get("outcome") == "REJECTED_BY_HUMAN"
                and str(entry.get("requestedProduct", "")).lower() == requested_product.lower()
                and entry.get("finalProduct")
            ):
                rejected_before.add(str(entry["finalProduct"]).lower())

        compliant: list[dict[str, Any]] = []
        skipped_from_memory: list[str] = []
        disqualified: list[str] = []

        for item in alternatives:
            name = str(item.get("name", ""))
            price = int(item.get("price", 0))
            stock = int(item.get("stockQty", 0))
            total = price * requested_qty

            if name.lower() == requested_product.lower():
                continue

            if name.lower() in rejected_before:
                skipped_from_memory.append(f"{name} (previously rejected by human reviewer)")
                continue

            if stock < requested_qty:
                disqualified.append(f"{name} (stock {stock} < requested {requested_qty})")
                continue

            if total > max_budget:
                disqualified.append(f"{name} (total INR {total} > budget INR {max_budget})")
                continue

            compliant.append(
                {
                    "name": name,
                    "unitPrice": price,
                    "stockQty": stock,
                    "totalCost": total,
                    "budgetRemaining": max_budget - total,
                }
            )

        compliant.sort(key=lambda c: c["totalCost"])
        selected = compliant[0] if compliant else None

        return {
            "selected": selected,
            "requiresHitl": selected is not None,
            "skippedFromMemory": skipped_from_memory,
            "disqualified": disqualified,
            "rejectedBefore": sorted(rejected_before),
        }
