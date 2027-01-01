# A2A Order Bridge

A cross-language multi-agent order orchestration system bridging a **Python Supervisor & Policy Agent** with a **Java Spring Boot Inventory Agent** over the **A2A v1.0 JSON-RPC protocol**, backed by **persistent cross-run negotiation memory**, **Human-in-the-Loop (HITL) approvals**, and a live browser **Control Room**.

![A2A Order Bridge — HITL Control Room](docs/dashboard.jpeg)

> **Why this project exists:** Demonstrates real agent-to-agent interoperability across ecosystems (Python ↔ Java) using standard Agent Card discovery, multi-round task state negotiation (`TASK_STATE_INPUT_REQUIRED` → `TASK_STATE_COMPLETED`), database-persisted human approval gates, and memory-informed decision making that avoids repeating rejected proposals.

---

## Architecture

```mermaid
flowchart LR
    User["Human Reviewer<br/>(Browser UI / CLI)"] <-->|HTTP / Live Polling| UI["HITL Control Room<br/>frontend/index.html<br/>(:3000)"]
    UI <-->|"POST /api/run<br/>GET /api/health"| API["Python Supervisor API<br/>api_server.py (:3000)"]

    subgraph PyAgents["buyer-agent-python"]
        API --> Sup["Supervisor Orchestrator<br/>(supervisor.py / api_server.py)"]
        Sup <--> Pol["Policy & Budget Agent<br/>(policy_agent.py)"]
        Sup --> Client["InventoryA2AClient<br/>(inventory_client.py)"]
    end

    Client -->|"1. GET /.well-known/agent-card.json<br/>2. POST / (A2A v1.0 SendMessage)"| A2A["A2aController + A2aTaskService<br/>Spring Boot 4.1.1 (:8080)"]
    Client -->|"GET/POST /api/workflow/*"| WF["WorkflowController + WorkflowService<br/>(HITL & Memory REST APIs)"]
    UI -->|"GET /api/products<br/>POST /api/workflow/approvals/{id}/resolve"| WF

    A2A --> Inv["InventoryService"]
    WF --> Inv
    Inv --> DB[("H2 File-Backed DB<br/>jdbc:h2:file:./data/inventorydb<br/>products · pending_approvals · negotiation_logs")]
```

### Multi-Agent Execution Flow

1. **Discovery (`/.well-known/agent-card.json`)** — The Python Supervisor inspects the Java agent's A2A v1.0 Agent Card and verifies it advertises the `reserve-order` skill before delegating.
2. **Memory Recall (`GET /api/workflow/memory`)** — Loads prior negotiation logs for the requested product, flagging any substitutes previously marked `REJECTED_BY_HUMAN`.
3. **Delegation to Worker 1 (Java Inventory Agent)** — Sends a JSON-RPC `SendMessage` request with `A2A-Version: 1.0` and a shared `contextId`.
   - If stock and budget allow, Java reserves atomically and returns `TASK_STATE_COMPLETED` (`AUTO_RESERVED`).
   - Otherwise, Java returns `TASK_STATE_INPUT_REQUIRED` (`INSUFFICIENT_STOCK` or `OVER_BUDGET`) along with in-category alternatives.
4. **Delegation to Worker 2 (Policy & Budget Agent)** — Filters alternatives against requested quantity, max budget, and past human rejections, selecting the lowest-cost compliant substitute.
5. **Human-in-the-Loop Gate (`PendingApproval`)** — When a substitute is required, execution pauses and persists a `PENDING` approval row in Hibernate. Approving via the browser UI or CLI atomically reserves stock; rejecting saves the reason as `REJECTED_BY_HUMAN` so future runs skip that substitute automatically.

---

## Tech Stack

| Layer | Technologies |
| :--- | :--- |
| **Inventory Agent (Backend)** | Java 17, Spring Boot 4.1.1, Spring WebMVC, Spring Data JPA / Hibernate, H2 (file-backed) |
| **Supervisor & Policy Agent** | Python 3.11+, `httpx`, standard library `http.server` (`ThreadingHTTPServer`) |
| **Protocol** | A2A v1.0 (Agent Card discovery, JSON-RPC 2.0 `SendMessage` / `GetTask`, `A2A-Version: 1.0` header) |
| **Control Room UI** | Vanilla HTML5 / CSS3 / JavaScript (zero build step, 3-second live polling) |
| **Tooling** | Maven Wrapper (`mvnw.cmd`), Python `.venv`, Postman, Git |

---

## Project Structure

```text
a2a-order-bridge/
├── inventory-agent-java/
│   ├── pom.xml
│   ├── mvnw / mvnw.cmd
│   └── src/main/
│       ├── java/com/divya/inventory/
│       │   ├── InventoryAgentApplication.java
│       │   ├── A2aController.java              # Agent Card & JSON-RPC 2.0 endpoint
│       │   ├── A2aTaskService.java             # Intent parsing, budget/stock checks & task store
│       │   ├── CorsConfig.java                 # Cross-origin support for browser UI
│       │   ├── DataSeeder.java                 # Seeds 5 products when DB is empty
│       │   ├── InventoryController.java        # /api/products endpoints
│       │   ├── InventoryService.java           # Stock checks & atomic reservations
│       │   ├── NegotiationLog.java             # Cross-run memory entity
│       │   ├── NegotiationLogRepository.java
│       │   ├── PendingApproval.java            # HITL approval state entity
│       │   ├── PendingApprovalRepository.java
│       │   ├── Product.java
│       │   ├── ProductRepository.java
│       │   ├── WorkflowController.java         # /api/workflow/* endpoints
│       │   └── WorkflowService.java            # Approval resolution & memory logging
│       └── resources/
│           └── application.yml                 # Port 8080, file-backed H2 & /h2-console
├── buyer-agent-python/
│   ├── requirements.txt                        # httpx>=0.27.0
│   ├── inventory_client.py                     # A2A v1.0 & workflow REST client
│   ├── policy_agent.py                         # Specialist #2: budget, stock & rejection rules
│   ├── supervisor.py                           # Interactive CLI orchestrator
│   └── api_server.py                           # Serves dashboard UI & POST /api/run on :3000
├── frontend/
│   └── index.html                              # HITL Control Room dashboard
├── docs/
│   └── dashboard.png                           # Control Room screenshot
└── postman/                                    # API testing collections
```

---

## Seeded Inventory Catalog

On first boot (empty database), `DataSeeder` inserts 5 items (27 units total):

| ID | Product | Category | Price (INR) | Initial Stock |
| :---: | :--- | :--- | :---: | :---: |
| 1 | Wireless Keyboard | keyboards | 2200 | 2 |
| 2 | Wired Keyboard | keyboards | 900 | 10 |
| 3 | Gaming Mouse | mice | 1499 | 6 |
| 4 | USB-C Hub | accessories | 1800 | 4 |
| 5 | Laptop Stand | accessories | 1200 | 5 |

---

## Quick Start (Windows PowerShell)

### Prerequisites
- **JDK 17+** (with `JAVA_HOME` set)
- **Python 3.11+**

### 1. Clone the repository

```powershell
git clone [https://github.com/Divya-shr/A2A-order-bridge.git](https://github.com/Divya-shr/A2A-order-bridge.git)
cd A2A-order-bridge
```

### 2. Terminal 1 — Start the Java Inventory Agent (`:8080`)

```powershell
cd inventory-agent-java
.\mvnw.cmd clean spring-boot:run
```

Confirm startup when the log shows `Tomcat started on port 8080`.
- Agent Card: `http://localhost:8080/.well-known/agent-card.json`
- Products API: `http://localhost:8080/api/products`
- H2 Console: `http://localhost:8080/h2-console` *(JDBC URL: `jdbc:h2:file:./data/inventorydb`, User: `sa`, Password: blank)*

### 3. Terminal 2 — Start the Python Supervisor API & Control Room (`:3000`)

```powershell
cd buyer-agent-python
python -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements.txt
.\.venv\Scripts\python.exe api_server.py
```

Open **`http://localhost:3000`** in your browser. Both **`Backend Online (8080)`** and **`Supervisor API Ready`** should display green.

*(Optional — macOS/Linux: replace `.\mvnw.cmd` with `./mvnw` and `.\.venv\Scripts\python.exe` with `.venv/bin/python`.)*

### Optional: Run via Interactive CLI

```powershell
cd buyer-agent-python
.\.venv\Scripts\python.exe supervisor.py --product "Wireless Keyboard" --qty 3 --budget 4000
```

At the HITL prompt, choose **`a`** (Approve & Reserve), **`r`** (Reject & remember), or **`l`** (Leave Pending for browser review).

---

## Demo Scenarios to Try

| Scenario | Input (Product / Qty / Budget) | Expected Behavior |
| :--- | :--- | :--- |
| **HITL Pause & Approve** | `Wireless Keyboard` / `3` / `4000` | Stock is only `2`. Policy selects `Wired Keyboard` (INR 2700 ≤ 4000) and creates a `PENDING` approval. Click **Approve & Reserve** → stock drops `10 → 7`, logged as `APPROVED_AND_RESERVED`. |
| **Cross-Run Rejection Memory** | `Wireless Keyboard` / `3` / `4000` | Click **Reject** on the paused `Wired Keyboard` proposal, then run the exact same request again. Policy detects `REJECTED_BY_HUMAN` in memory, prints `[Memory Skip]`, and returns `NO_COMPLIANT_OPTION` without pausing again. |
| **Direct Auto-Reserve** | `Gaming Mouse` / `2` / `4000` | Enough stock (`6`) and within budget (INR 2998 ≤ 4000). Immediately reserves (`6 → 4`) and logs `AUTO_RESERVED`. |

> **Reset demo state:** Stop Spring Boot (`Ctrl + C`), delete `inventory-agent-java/data/`, and restart Terminal 1 to re-seed the original 5 products and clear history.

---

## API & A2A v1.0 Reference

### Java Inventory Agent (`http://localhost:8080`)

| Method | Path | Purpose |
| :---: | :--- | :--- |
| `GET` | `/.well-known/agent-card.json` | A2A v1.0 Agent Card discovery |
| `POST` | `/` | A2A v1.0 JSON-RPC 2.0 endpoint (`A2A-Version: 1.0`; methods: `SendMessage`, `GetTask`) |
| `GET` | `/api/products` | List current warehouse inventory |
| `POST` | `/api/products/reserve?name=...&qty=...` | Direct atomic stock reservation |
| `GET` | `/api/workflow/approvals?status=...` | List HITL approvals (optional filter: `PENDING`, `APPROVED`, `REJECTED`, `FAILED`) |
| `POST` | `/api/workflow/approvals` | Create a persisted `PendingApproval` entry |
| `POST` | `/api/workflow/approvals/{id}/resolve?approve=true\|false&note=...` | Resolve a pending approval (blocks double-resolution with HTTP `409`) |
| `GET` | `/api/workflow/memory?product=...&contextId=...` | Retrieve cross-run negotiation history |
| `POST` | `/api/workflow/memory` | Append a `NegotiationLog` event |

### Python Supervisor API (`http://localhost:3000`)

| Method | Path | Purpose |
| :---: | :--- | :--- |
| `GET` | `/` | Serves the HITL Control Room (`frontend/index.html`) |
| `GET` | `/api/health` | Supervisor API health check |
| `POST` | `/api/run` | Executes a supervisor workflow (`{"product": "...", "qty": 3, "budget": 4000}`) and returns the full step trace |

### Sample A2A v1.0 Request

```json
{
  "jsonrpc": "2.0",
  "id": "req-1",
  "method": "SendMessage",
  "params": {
    "message": {
      "messageId": "msg-001",
      "contextId": "ctx-demo1",
      "role": "ROLE_USER",
      "parts": [{ "text": "Check stock and reserve 3 Wireless Keyboard under INR 4000." }]
    }
  }
}
```

---

## Key Engineering Highlights

- **Prevented double-mutation bug under Hibernate first-level cache** (`open-in-view`): computed `remainingStock` prior to calling the transactional reservation service so A2A metadata matches the persisted database value.
- **Idempotent HITL state transitions:** `resolveApproval` rejects re-resolution of non-`PENDING` records with HTTP `409 Conflict`, preventing duplicate stock deductions.
- **Zero-key reproducible architecture:** Deterministic rule-based parsing and policy agents make the multi-agent protocol, state persistence, and cross-run memory testable offline without external LLM API quotas.
- **Restart-safe persistence:** File-backed H2 (`./data/inventorydb`) preserves inventory levels, approval audit trails, and rejection history across JVM restarts.

---

## Future Enhancements

- Swap H2 datasource for PostgreSQL + Docker Compose for one-command containerized startup.
- Add optional LLM-powered natural-language intent parsing and negotiation explanations behind the existing `A2aTaskService` and `PolicyBudgetAgent` interfaces.
- Support streaming task updates (`streaming: true`) and Server-Sent Events (SSE) in the Control Room.
- Add automated JUnit + `pytest` integration suites covering A2A discovery, double-approval protection, and memory-skip behavior.

---

## Author

**Konni Divya** — [GitHub](https://github.com/Divya-shr)
