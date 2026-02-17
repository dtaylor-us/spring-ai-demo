# MISO Grid AI Assistant — Technical Documentation

## Table of Contents

1. [System Overview](#system-overview)
2. [Architecture](#architecture)
3. [Request Lifecycle](#request-lifecycle)
4. [Component Reference](#component-reference)
   - [AI Layer](#ai-layer)
   - [Tool System](#tool-system)
   - [RAG Pipeline](#rag-pipeline)
   - [Domain Services](#domain-services)
   - [Domain Model](#domain-model)
   - [Controllers](#controllers)
   - [Security](#security)
   - [Observability](#observability)
5. [Configuration Reference](#configuration-reference)
6. [LLM Provider Modes](#llm-provider-modes)
7. [API Specification](#api-specification)
8. [Knowledge Base](#knowledge-base)
9. [Error Handling & Resilience](#error-handling--resilience)
10. [Build & Dependency Summary](#build--dependency-summary)

---

## System Overview

The MISO Grid AI Assistant is a Spring Boot 3.4.1 application (Java 21) that provides an AI-powered conversational interface for grid operators. It combines:

- **LLM integration** (OpenAI API or keyword-based mock) for natural language understanding
- **Tool calling** for retrieving structured grid operations data (LMP pricing, load forecasts, outages, congestion)
- **Retrieval-Augmented Generation (RAG)** via an in-memory vector store seeded with operational knowledge base articles
- **Simulated domain services** that mimic real-time MISO data sources with configurable latency

The application exposes a single chat endpoint (`POST /ai/chat`) and a browser-based demo UI at `/demo`.

---

## Architecture

```
┌─────────────┐   POST /ai/chat   ┌──────────────────┐
│  Client /    │ ────────────────► │ AiChatController │
│  Demo UI     │                   └────────┬─────────┘
└─────────────┘                             │
                                            ▼
                                  ┌──────────────────┐
                                  │   LlmService     │ (interface)
                                  │  ┌─────────────┐ │
                                  │  │ OpenAiLlm   │ │  ← real LLM path
                                  │  │ Service     │ │
                                  │  └──────┬──────┘ │
                                  │         │        │
                                  │  ┌──────▼──────┐ │
                                  │  │ MockLlm     │ │  ← keyword-based fallback
                                  │  │ Service     │ │
                                  │  └─────────────┘ │
                                  └────────┬─────────┘
                                           │
                          ┌────────────────┼────────────────┐
                          ▼                ▼                ▼
                  ┌──────────────┐ ┌──────────────┐ ┌─────────────────┐
                  │ GridTool     │ │ InMemory     │ │ LlmOrchestrator │
                  │ Registry     │ │ VectorStore  │ │ (keyword router)│
                  └──────┬───────┘ └──────────────┘ └─────────────────┘
                         │
          ┌──────────────┼──────────────┬──────────────┐
          ▼              ▼              ▼              ▼
  ┌─────────────┐ ┌───────────┐ ┌───────────┐ ┌──────────────┐
  │ LmpPricing  │ │ LoadFore  │ │ Outage    │ │ Congestion   │
  │ Service     │ │ castSvc   │ │ Service   │ │ Service      │
  └─────────────┘ └───────────┘ └───────────┘ └──────────────┘
```

### Layer Responsibilities

| Layer | Package | Purpose |
|-------|---------|---------|
| **Controller** | `controller` | HTTP endpoints, request validation |
| **AI** | `ai` | LLM orchestration, tool calling, RAG context injection |
| **Config** | `config` | Bean wiring, security, provider selection |
| **Service** | `service` | Simulated grid data generation, KB search |
| **Domain** | `domain.model`, `domain.dto` | Data records (DTOs, entities) |
| **VectorStore** | `vectorstore` | Embedding computation, document storage, similarity search |

---

## Request Lifecycle

A `POST /ai/chat` request flows through these stages:

### 1. Validation & Dispatch
`AiChatController` receives a `ChatRequest` (validated via `@Valid` — message must be non-blank) and delegates to `LlmService.chat()`.

### 2. Correlation ID Assignment
A UUID correlation ID is generated and placed into the MDC (`org.slf4j.MDC`) for log tracing. Every log line in the request includes `[cid=<uuid>]`.

### 3. RAG Context Retrieval (OpenAI path only)
The user's query is embedded using `InMemoryVectorStore.computeEmbedding()` (deterministic 16-dim hash vector). The top-3 knowledge base documents by cosine similarity are retrieved and injected into the LLM's system prompt.

### 4. LLM Invocation
- **OpenAI path**: A Chat Completions API call is made to `/v1/chat/completions` with the system prompt (containing tool descriptions + RAG context) and the user message. The response text is parsed line-by-line for embedded tool-call JSON.
- **Mock path**: `LlmOrchestrator` pattern-matches keywords in the user message to determine which tools to invoke.

### 5. Tool Execution
Identified tools are resolved from `GridToolRegistry` and invoked. Each invocation is timed and recorded as a `ToolInvocation` (tool name, arguments, result, latency).

### 6. Response Assembly
A `ChatResponse` is constructed containing:
- The LLM reply text (with tool outputs inlined)
- List of `ToolInvocation` traces
- RAG context snippets used
- Total request latency in milliseconds
- Correlation ID

---

## Component Reference

### AI Layer

#### `LlmService` (interface)
```java
public interface LlmService {
    ChatResponse chat(ChatRequest request);
}
```
Single-method contract implemented by both `OpenAiLlmService` and `MockLlmService`.

#### `OpenAiLlmService`
Real LLM integration via Spring WebFlux `WebClient`.

**Key behaviors:**
- Builds a system prompt containing available tool descriptions and top-3 RAG snippets
- Calls OpenAI `/v1/chat/completions` endpoint
- Parses the LLM response line-by-line, detecting JSON objects with a `"tool"` key
- Executes detected tool calls via `GridToolRegistry`
- On failure, falls back to `LlmOrchestrator` (keyword-based) and prefixes the reply with `[Fallback mode - OpenAI unavailable]`

**Tool-call convention**: The LLM is instructed to embed tool calls as JSON lines:
```json
{"tool": "getCurrentPrices", "arguments": "all"}
```

**Retry policy**: 3 retries with exponential backoff (2s initial) on HTTP 429 and 5xx responses. Custom `onStatus` handler converts 429 responses into retryable exceptions.

#### `MockLlmService`
Delegates entirely to `LlmOrchestrator`. Used when no OpenAI API key is configured.

#### `LlmOrchestrator`
Keyword-based tool router. Scans the user message (lowercased) for trigger words:

| Keywords | Tool Invoked |
|----------|-------------|
| `price`, `lmp`, `cost` | `getCurrentPrices("all")` |
| `forecast`, `load`, `demand` | `getForecasts("all")` |
| `outage`, `failure`, `trip` | `getOutages()` |
| `congestion`, `constraint`, `shadow` | `getCongestionAlerts()` |
| `knowledge`, `procedure`, `how to`, `explain`, `what is` | `searchKB(message)` |
| *(no match)* | `searchKB(message)` + general help text |

Multiple tool groups can trigger in a single request (non-exclusive matching).

#### `RagService`
Wraps `InMemoryVectorStore` for embedding computation and document retrieval. Configured as a bean in `AiConfig`.

---

### Tool System

#### `GridToolRegistry`
A map-based registry of named tools. Each tool is represented as a `ToolInvoker` functional interface:

```java
public interface ToolInvoker {
    Object invoke(String args);
}
```

**Registered tools:**

| Name | Arguments | Returns | Backing Service |
|------|-----------|---------|-----------------|
| `getCurrentPrices` | region name or `"all"` | `List<LmpPrice>` | `LmpPricingService` |
| `getForecasts` | region name or `"all"` | `List<LoadForecast>` | `LoadForecastService` |
| `getOutages` | *(none)* | `List<Outage>` | `OutageService` |
| `getCongestionAlerts` | *(none)* | `List<CongestionAlert>` | `CongestionService` |
| `searchKB` | query string | `List<KnowledgeBaseArticle>` | `KnowledgeBaseService` |
| `summarizeAndSuggestActions` | question string | `String` | Direct implementation |

#### `GridTools`
Thin delegation layer that adapts `ToolInvoker.invoke(String)` calls to typed service method calls. Wired in `AiConfig` via constructor injection of all five domain services.

---

### RAG Pipeline

#### `InMemoryVectorStore`
Loads knowledge base articles from `classpath:knowledge-base/*.txt` at construction time.

**Document loading**: Each `.txt` file is parsed for `Title:` and `Category:` header lines. The remainder becomes the document body. The document ID is derived from the filename (uppercased, hyphens → underscores).

**Embedding function**: Deterministic 16-dimensional hash-based embedding:
```java
double[] vec = new double[16];
int h = text.hashCode();
for (int i = 0; i < vec.length; i++) {
    vec[i] = (double) ((h >> (i * 3)) & 0x7F) / 127.0;
}
```
This is not a semantic embedding — it produces consistent vectors for identical strings, enabling demo-quality similarity search without an external embedding model.

**Similarity**: Cosine similarity between embedding vectors:
$$\text{cosine}(\mathbf{a}, \mathbf{b}) = \frac{\mathbf{a} \cdot \mathbf{b}}{\|\mathbf{a}\| \cdot \|\mathbf{b}\|}$$

#### `KnowledgeBaseService`
Performs vector similarity search with configurable `top-k` (default: 3) and `similarity-threshold` (default: 0.15). Results are sorted by descending relevance score and returned as `KnowledgeBaseArticle` records including the computed relevance score.

---

### Domain Services

All domain services share these characteristics:
- Annotated with `@Service` (Spring-managed singletons)
- Instrumented with Micrometer `Timer` for latency metrics
- Configurable simulated latency (`grid-assistant.services.simulated-latency-ms`, default 120ms) with ±50ms random jitter
- Log all operations with correlation ID from MDC

#### `LmpPricingService`
Returns simulated Locational Marginal Prices for 8 pricing zones.

**Data**: Static base prices per zone with small random jitter (±$1.00/MWh) applied per request. Each `LmpPrice` contains:
- Energy component (base: $26.80–$35.20/MWh)
- Congestion component (base: $1.50–$10.15/MWh)
- Loss component (base: $0.65–$1.50/MWh)
- Computed `totalLmp()` = sum of all three

**Filtering**: Supports region filter by exact or partial (contains) match. `"all"` or blank returns all 8 zones.

#### `LoadForecastService`
Returns simulated load forecasts for 5 MISO regions (Central, South, North, East, West).

**Data**: Static base loads per region (38,000–92,000 MW range) with ±1,000 MW random jitter. Each `LoadForecast` contains:
- Current load and forecasted peak in MW
- Peak time (6 hours ahead)
- 24-hour hourly forecast array using sinusoidal interpolation:
$$\text{forecast}(h) = \text{current} + (\text{peak} - \text{current}) \cdot \sin\left(\frac{\pi \cdot h}{24}\right)$$

#### `OutageService`
Returns 4 hardcoded outage scenarios:

| ID | Facility | Type | Region | Status |
|----|----------|------|--------|--------|
| OUT-001 | Prairie Wind Farm Unit 3 | Generator | Central | Forced |
| OUT-002 | Lakeside-Riverside 345kV Line | Transmission | North | Planned |
| OUT-003 | Delta Gas Turbine Unit 1 | Generator | South | Forced |
| OUT-004 | Metro Substation Transformer T2 | Transformer | East | Emergency |

Timestamps are relative to the current time (start: 0.5–4h ago, end: 8–24h ahead).

#### `CongestionService`
Returns 3 hardcoded congestion alerts:

| ID | Constraint | Severity | Shadow Price |
|----|-----------|----------|-------------|
| CNG-001 | Central-South Interface | HIGH | $45.20 |
| CNG-002 | North-Central 345kV Corridor | MEDIUM | $12.80 |
| CNG-003 | Metro Load Pocket Import Limit | CRITICAL | $78.50 |

Each alert includes flow/limit MW values and a recommended operator action.

---

### Domain Model

All domain objects are Java `record` types (immutable value objects):

#### DTOs (`domain.dto`)

| Record | Fields | Purpose |
|--------|--------|---------|
| `ChatRequest` | `message` (validated `@NotBlank`), `sessionId` | Inbound chat request |
| `ChatResponse` | `reply`, `toolInvocations`, `ragContextSnippets`, `totalLatencyMs`, `correlationId` | Full response with metadata |
| `ToolInvocation` | `toolName`, `arguments`, `result`, `latencyMs` | Individual tool execution trace |

#### Models (`domain.model`)

| Record | Fields |
|--------|--------|
| `LmpPrice` | `zone`, `energyComponent`, `congestionComponent`, `lossComponent`, `unit`, `timestamp` + `totalLmp()` method |
| `LoadForecast` | `region`, `currentLoadMw`, `forecastedPeakMw`, `peakTime`, `hourlyForecasts`, `generatedAt` |
| `LoadForecast.HourlyForecast` | `hourAhead`, `forecastMw` |
| `Outage` | `outageId`, `facilityName`, `facilityType`, `region`, `capacityMw`, `status`, `cause`, `startTime`, `estimatedEndTime` |
| `CongestionAlert` | `alertId`, `constraintName`, `affectedZones`, `severity`, `shadowPrice`, `flowMw`, `limitMw`, `recommendedAction`, `timestamp` |
| `KnowledgeBaseArticle` | `id`, `title`, `content`, `category`, `relevanceScore` |

#### Vector Store (`vectorstore`)

| Record | Fields |
|--------|--------|
| `VectorDocument` | `id`, `title`, `content`, `category`, `embedding` (double[16]) |

---

### Controllers

#### `AiChatController`
- **Endpoint**: `POST /ai/chat`
- **Consumes**: `application/json` (`ChatRequest`)
- **Produces**: `application/json` (`ChatResponse`)
- **Validation**: `@Valid` triggers Bean Validation on `ChatRequest.message`

#### `DemoController`
- **Endpoint**: `GET /demo`
- **Behavior**: Forwards to `demo.html` via `forward:/demo.html`
- The demo UI is a single-page dark-themed chat interface with quick-action buttons for common queries

---

### Security

`SecurityConfig` configures Spring Security for stateless API usage:
- **CSRF**: Disabled (stateless API)
- **Session**: `STATELESS` policy
- **Authorization**: All endpoints are `permitAll()` — no authentication required
  - `/ai/**`, `/demo/**`, `/actuator/**`, static assets all explicitly permitted

---

### Observability

#### Metrics (Micrometer + Prometheus)
Each domain service registers a `Timer`:
- `grid.tool.lmp_pricing` — LMP pricing request duration
- `grid.tool.load_forecast` — Load forecast request duration
- `grid.tool.outage` — Outage retrieval duration
- `grid.tool.congestion` — Congestion alert retrieval duration
- `grid.tool.knowledge_base` — KB search duration

Metrics are exposed via:
- `GET /actuator/metrics` — JSON metrics
- `GET /actuator/prometheus` — Prometheus scrape endpoint

#### Logging
- **Framework**: SLF4J + Logback
- **Pattern**: `%d{ISO8601} [%thread] [%X{correlationId}] %-5level %logger{36} - %msg%n`
- **Correlation ID**: UUID per request, propagated via MDC to all log statements
- **Level**: `DEBUG` for `org.misoenergy.gridassistant`

#### Health
- `GET /actuator/health` — with `show-details: always`

---

## Configuration Reference

All properties are defined in `application.yml` with environment variable overrides:

| Property | Env Variable | Default | Description |
|----------|-------------|---------|-------------|
| `server.port` | — | `8080` | HTTP listen port |
| `grid-assistant.llm.provider` | `LLM_PROVIDER` | `mock` | LLM backend: `mock`, `openai`, `ollama` |
| `grid-assistant.llm.openai-api-key` | `OPENAI_API_KEY` | *(empty)* | OpenAI API key |
| `grid-assistant.llm.openai-model` | `OPENAI_MODEL` | `gpt-4.1-mini` | OpenAI model name |
| `grid-assistant.llm.openai-base-url` | — | `https://api.openai.com` | OpenAI API base URL |
| `grid-assistant.llm.ollama-base-url` | `OLLAMA_BASE_URL` | `http://localhost:11434` | Ollama base URL |
| `grid-assistant.llm.ollama-model` | `OLLAMA_MODEL` | `llama3.1` | Ollama model name |
| `grid-assistant.llm.temperature` | — | `0.3` | LLM sampling temperature |
| `grid-assistant.llm.max-tokens` | — | `4096` | Max response tokens |
| `grid-assistant.rag.top-k` | — | `3` | Number of RAG documents to retrieve |
| `grid-assistant.rag.similarity-threshold` | — | `0.15` | Minimum cosine similarity for RAG results |
| `grid-assistant.services.simulated-latency-ms` | — | `120` | Base simulated service latency |

---

## LLM Provider Modes

### Mock Mode (default)
```bash
./mvnw spring-boot:run
```
Uses `LlmOrchestrator` keyword matching. No external API calls. Suitable for development, testing, and demos without API keys.

### OpenAI Mode
```bash
LLM_PROVIDER=openai OPENAI_API_KEY=sk-... ./mvnw spring-boot:run
```
Calls OpenAI Chat Completions API. Falls back to mock mode on API failure. Requires a funded OpenAI account.

### Provider Selection Logic (`AiConfig.llmService()`)
```
if provider == "openai" AND apiKey is non-blank:
    → OpenAiLlmService (with fallback to LlmOrchestrator)
else:
    → MockLlmService (pure keyword-based)
```

---

## API Specification

### `POST /ai/chat`

**Request Body:**
```json
{
  "message": "What are the current LMP prices?",
  "sessionId": "optional-session-id"
}
```

**Response Body:**
```json
{
  "reply": "Current LMP prices:\n[Zone 1] ...",
  "toolInvocations": [
    {
      "toolName": "getCurrentPrices",
      "arguments": "region=all",
      "result": "[LmpPrice[zone=Zone 1, ...], ...]",
      "latencyMs": 135
    }
  ],
  "ragContextSnippets": [
    "KB seed: miso operations",
    "lmp-pricing-guide"
  ],
  "totalLatencyMs": 287,
  "correlationId": "a1b2c3d4-e5f6-..."
}
```

**Error Responses:**
- `400 Bad Request` — blank or missing `message` field
- `500 Internal Server Error` — unexpected exceptions (OpenAI path falls back before this)

### `GET /demo`
Returns the single-page chat demo UI.

### `GET /actuator/health`
Spring Boot health endpoint (details always shown).

### `GET /actuator/prometheus`
Prometheus metrics scrape endpoint.

---

## Knowledge Base

Four articles are loaded from `src/main/resources/knowledge-base/`:

| File | Document ID | Title |
|------|------------|-------|
| `miso-operations.txt` | `MISO_OPERATIONS` | MISO Operations Overview |
| `outage-procedures.txt` | `OUTAGE_PROCEDURES` | Outage Procedures |
| `congestion-management.txt` | `CONGESTION_MANAGEMENT` | Congestion Management |
| `lmp-pricing-guide.txt` | `LMP_PRICING_GUIDE` | LMP Pricing Guide |

**Format**: Each file contains `Title:` and `Category:` header lines. The remaining text forms the document body, which is embedded and stored in the vector store.

---

## Error Handling & Resilience

### OpenAI Retry Policy
`OpenAiLlmService` implements reactive retry via `Retry.backoff()`:

| Parameter | Value |
|-----------|-------|
| Max Retries | 3 |
| Initial Backoff | 2 seconds |
| Backoff Strategy | Exponential |
| Retryable Status Codes | 429 (Too Many Requests), 5xx (Server Errors) |

### Graceful Fallback
If all retries are exhausted or any non-retryable exception occurs, `OpenAiLlmService` catches the exception and delegates to `LlmOrchestrator` (the same keyword engine used by `MockLlmService`). The response is prefixed with `[Fallback mode - OpenAI unavailable]`.

### Simulated Latency
All domain services introduce artificial latency (`Thread.sleep`) to simulate real-world backend response times. This is configurable and defaults to 120ms + 0–50ms random jitter.

---

## Build & Dependency Summary

### Build
```bash
./mvnw clean package        # Compile, test, package JAR
./mvnw spring-boot:run      # Run in development mode
```

### Runtime Requirements
- Java 21+
- Maven 3.9+ (wrapper included)

### Key Dependencies

| Dependency | Purpose |
|-----------|---------|
| `spring-boot-starter-web` | REST API, embedded Tomcat |
| `spring-boot-starter-webflux` | `WebClient` for non-blocking OpenAI HTTP calls |
| `spring-boot-starter-actuator` | Health, metrics, Prometheus endpoints |
| `spring-boot-starter-security` | Security filter chain (configured as permit-all) |
| `spring-boot-starter-validation` | Bean Validation (`@NotBlank`, `@Valid`) |
| `jackson-databind` + `jackson-datatype-jsr310` | JSON serialization with Java Time support |
| `micrometer-core` + `micrometer-registry-prometheus` | Application metrics and Prometheus export |
