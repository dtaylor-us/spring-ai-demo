# MISO Grid AI Assistant

An AI-powered assistant for MISO (Midcontinent Independent System Operator) grid operators. Built with Spring Boot, it provides real-time grid operations data through a conversational interface backed by LLM tool-calling and RAG (Retrieval-Augmented Generation).

## Features

- **LMP Pricing** — Real-time Locational Marginal Pricing across 8 MISO zones
- **Load Forecasting** — 24-hour load forecasts for 5 regions with hourly granularity
- **Outage Monitoring** — Active outage tracking (planned, forced, emergency)
- **Congestion Alerts** — Transmission congestion detection with severity levels and recommended actions
- **Knowledge Base (RAG)** — In-memory vector store with cosine similarity search over MISO operations docs
- **Tool Calling** — LLM-driven tool selection and execution with full invocation tracing
- **Observability** — Correlation IDs, Micrometer timers, Prometheus metrics, Spring Actuator

## Tech Stack

- Java 21
- Spring Boot 3.4.1
- Spring WebFlux (WebClient for OpenAI API)
- Spring Security
- Micrometer + Prometheus
- Jackson for JSON serialization

## Quick Start

### Prerequisites

- Java 21+
- Maven 3.9+ (or use the included Maven wrapper)

### Run with Mock LLM (no API key needed)

```bash
./mvnw spring-boot:run
```

### Run with OpenAI

```bash
export LLM_PROVIDER=openai
export OPENAI_API_KEY=sk-your-api-key-here

./mvnw spring-boot:run
```

Or as a one-liner:

```bash
LLM_PROVIDER=openai OPENAI_API_KEY=sk-... ./mvnw spring-boot:run
```

### Build & Run as JAR

```bash
./mvnw clean package -DskipTests
java -jar target/grid-assistant-1.0.0-SNAPSHOT.jar
```

## API

### Chat Endpoint

```
POST /ai/chat
Content-Type: application/json

{
  "message": "Show me current LMP prices and any congestion alerts",
  "sessionId": "optional-session-id"
}
```

**Response:**

```json
{
  "reply": "Current LMP prices:\n...",
  "toolInvocations": [
    {
      "toolName": "getCurrentPrices",
      "arguments": "region=all",
      "result": "...",
      "latencyMs": 145
    }
  ],
  "ragContextSnippets": ["KB seed: miso operations"],
  "totalLatencyMs": 312,
  "correlationId": "a1b2c3d4-..."
}
```

### Demo UI

Open [http://localhost:8080/demo](http://localhost:8080/demo) for an interactive chat interface with quick-action buttons.

### Actuator Endpoints

| Endpoint | Description |
|---|---|
| `/actuator/health` | Health check with details |
| `/actuator/metrics` | Application metrics |
| `/actuator/prometheus` | Prometheus scrape endpoint |

## Configuration

All settings are in `src/main/resources/application.yml` and can be overridden via environment variables:

| Variable | Default | Description |
|---|---|---|
| `LLM_PROVIDER` | `mock` | LLM backend: `mock`, `openai` |
| `OPENAI_API_KEY` | *(empty)* | OpenAI API key |
| `OPENAI_MODEL` | `gpt-4o` | OpenAI model |
| `OLLAMA_BASE_URL` | `http://localhost:11434` | Ollama base URL |
| `OLLAMA_MODEL` | `llama3.1` | Ollama model |

## Project Structure

```
src/main/java/org/misoenergy/gridassistant/
├── GridAssistantApplication.java       # Entry point
├── ai/
│   ├── LlmService.java                # LLM interface
│   ├── MockLlmService.java            # Keyword-based mock (default)
│   ├── OpenAiLlmService.java          # OpenAI Chat Completions integration
│   ├── LlmOrchestrator.java           # Tool selection & execution engine
│   ├── GridToolRegistry.java          # Tool registry with named invokers
│   ├── GridTools.java                 # Tool method wrappers
│   └── RagService.java                # RAG retrieval helper
├── config/
│   ├── AiConfig.java                  # Bean wiring, LLM provider selection
│   └── SecurityConfig.java            # Security (permit-all for demo)
├── controller/
│   ├── AiChatController.java          # POST /ai/chat
│   └── DemoController.java            # GET /demo
├── domain/
│   ├── dto/                           # ChatRequest, ChatResponse, ToolInvocation
│   └── model/                         # LmpPrice, LoadForecast, Outage, CongestionAlert, etc.
├── service/
│   ├── LmpPricingService.java         # Simulated LMP pricing data
│   ├── LoadForecastService.java       # Simulated load forecasts
│   ├── OutageService.java             # Simulated outage data
│   ├── CongestionService.java         # Simulated congestion alerts
│   └── KnowledgeBaseService.java      # Vector similarity search over KB
└── vectorstore/
    ├── InMemoryVectorStore.java        # Deterministic embeddings + cosine similarity
    └── VectorDocument.java             # Document record

src/main/resources/
├── application.yml
├── banner.txt
├── knowledge-base/                     # RAG source documents
│   ├── miso-operations.txt
│   ├── congestion-management.txt
│   ├── outage-procedures.txt
│   └── lmp-pricing-guide.txt
└── static/
    └── demo.html                       # Chat UI
```

## Available Tools

The LLM can invoke these tools during a conversation:

| Tool | Arguments | Description |
|---|---|---|
| `getCurrentPrices` | `region` (or `all`) | LMP prices by zone |
| `getForecasts` | `region` (or `all`) | Load forecasts by region |
| `getOutages` | *(none)* | Current outage list |
| `getCongestionAlerts` | *(none)* | Active congestion alerts |
| `searchKB` | `query` | Knowledge base similarity search |
| `summarizeAndSuggestActions` | `question` | Generate action summary |

## Example Queries

- "Show me current LMP prices"
- "What are the active outages?"
- "Any congestion alerts?"
- "Show load forecasts for the Central region"
- "Show me prices and outages"
- "What is LMP pricing?"

## License

Private — internal use only.
