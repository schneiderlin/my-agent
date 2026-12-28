# BAML Relay

Pure BAML relay module for My Agent model work. It is a library of BAML
functions, not a service: no HTTP server, no database, no Thread state, and no
credentials at rest.

The relay owns:

- provider selection and rendering for built-in and custom models;
- agent-turn, knowledge-graph extraction and audit, compaction-summary, and
  thread-title model calls;
- bounded retries and stable error categories;
- tenant-attributed BAML trace metadata.

The caller keeps the agent loop, tool execution, prompt composition, Thread
history, delivery, and every durable fact.

## Layout

```text
baml_src/
  interface.baml          public types + relay_invoke / relay_invoke_stream
  internal/
    support.baml          validation, trace, tools, usage, result shaping
    models.baml           built-in and custom provider clients
    errors.baml           stable error normalization
    retry.baml            unary and streaming retry policy
    programs.baml         prompt specs + unary/stream program execution
    execution.baml        dispatch and the stable result envelope
  tests/
    relay_tests.baml      pure BAML tests
```

Only `interface.baml` is meant to be called from outside the component. The
internal files are implementation detail and can be reorganized without
changing the public request/result types.

## Public Surface

Typed BAML:

```baml
relay_invoke(request: RelayRequest) -> RelayResult
relay_invoke_stream(
    request: RelayRequest,
    on_event: (RelayStreamEvent) -> null,
) -> RelayResult
```

JSON wrappers for a Clojure/Jolt client that should not depend on generated BAML
types:

```baml
relay_invoke_json(request_json: string) -> string
relay_invoke_stream_json(
    request_json: string,
    on_event: (string) -> null,
) -> string
```

`relay_invoke` returns the final result only. `relay_invoke_stream` emits
`TextDelta`, `ReasoningDelta`, `ToolUseDone`, `Usage`, `Done`, and `Error`
events, then returns the same authoritative final result. `ToolUseDone.tool_use`
contains a complete model-proposed call (`id`, `name`, `args`); it does not execute
the tool. Tool execution always uses the final turn, never a stream fragment.
Partial tool-argument deltas are not forwarded.

### Enums And JSON

The public enums are ordinary BAML enums. `baml.json.to_string` /
`from_string` use their raw names (`"Builtin"`, `"Custom"`,
`"OpenAIChatCompletions"`, `"TextDelta"`, `"Error"`, ...). `@alias` is for
LLM-facing prompt/schema names, not for `baml.json`; these enums are not
model-generated, so no aliases are used. A lowercase JSON wire would need a
separate JSON DTO.

## Programs

- `AgentTurn` — the caller supplies the frozen system prompt, journal, and tool
  definitions. The relay renders and invokes one model round.
- `CompactionSummary` — a tool-free typed summary from covered and retained
  evidence.
- `GraphExtractor` — the same one-turn transport as `AgentTurn`, identified
  separately so a trace, a token budget or a future program-specific limit can
  tell knowledge-graph extraction apart from a Thread turn.
- `GraphAuditor` — the same one-turn transport for auditing proposed
  propositions against the live graph.
- `ThreadTitle` — a short title from a conversation snippet.

`invoke_stream` forwards deltas for `AgentTurn`, `GraphExtractor` and `GraphAuditor`.
`CompactionSummary` streams from the provider internally and emits only `Done`
after validating the complete summary. `ThreadTitle` emits `Done` after a unary call.

The graph programs execute as one agent turn: they receive a prompt, the journal
so far and tool declarations, and return one model turn. The multi-turn tool loop
— proposing propositions, reading the graph, submitting findings — stays with
the caller, exactly as it does for `AgentTurn`. A program is an identity, not a
capability.

## Models And Credentials

Built-in models: `minimax`, `kimi`, `deepseek`,
`opencode-go/deepseek-v4.1-flash`, and the Codex slugs.

Custom models support `openai-chat-completions`, `openai-responses`, and
`anthropic-messages`.

### Fixture Model

`RelayModelKind.Fixture` implements `ai.Client` and
`ai.stream.StreamingClient` without network I/O. `RelayFixture` controls:

- `mode: Fixed | Random`, `text`, `reasoning`, `text_length`, `seed`;
- simulated `input_tokens`, `output_tokens`, `reasoning_tokens`;
- optional `tool_name` / `tool_args_json`;
- `chunk_size` for streaming;
- `failures` / `failure_message` to exercise unary and streaming retry paths.

Random mode with a `seed` is deterministic. This is for tests and benchmarks.
It does not create a provider network span, so BAML trace does not record
provider usage for fixture calls; read `RelayResult.usage` when benchmarking.

Credentials are per request. Built-ins fall back to their provider environment
variable when `api_key` is absent; custom models require a key. Codex uses a
server-refreshed access token; the relay never refreshes or stores it.

The built-in catalog is code. Adding a built-in model or protocol is a relay
release, not runtime configuration.

## Tenant Usage

Every request carries an opaque `tenant_id`. The relay writes it, plus
`request_id` and `program`, into BAML trace metadata:

```baml
trace.context(metadata = {
    "tenant_id": request.tenant_id,
    "request_id": request.request_id,
    "program": request.program.to_string(),
})
```

BAML trace records provider usage automatically. No separate usage table is
needed. Query local BTEL recordings with `baml query`:

```sql
SELECT context_metadata['tenant_id'] AS tenant,
       temporary_projections['model_name'] AS model,
       count(*) AS provider_calls,
       sum(temporary_projections['input_tokens']) AS input_tokens,
       sum(temporary_projections['output_tokens']) AS output_tokens,
       sum(temporary_projections['cache_read_tokens']) AS cache_read_tokens,
       sum(temporary_projections['reasoning_tokens']) AS reasoning_tokens,
       round(sum(temporary_projections['cost']), 6) AS cost
FROM spans
WHERE span_type = 'network_span'
  AND temporary_projections IS NOT NULL
GROUP BY tenant, model
ORDER BY tenant, model;
```

Use `network_span` rows for provider-attempt accounting. Do not also sum
function-span projections for the same calls; those aggregate their children.

Recordings live under `<project-root>/.baml/btel/recordings`. Keep
`BAML_TELEMETRY` at its default `medium` (or higher); `off` disables the usage
facts. A multi-instance relay needs a shared recordings directory or a
per-instance aggregation step.

## Error And Retry Semantics

Errors carry a stable category, stage, model, optional provider status, safe
message, retryable flag, and internal diagnostic. Categories include
`Authentication`, `Configuration`, `RateLimit`, `Transport`, `InvalidRequest`,
`ContextOverflow`, `InvalidResponse`, `Provider`, `Timeout`, and `Internal`.

Each model round gets at most three attempts with exponential backoff. Only
network failures, rate limits, and timeouts retry. Streaming retries only before
any event was emitted; after that the failure is final. The relay never
silently falls back to another provider or model.

## Check And Test

From this component directory:

```sh
../../bin/baml check --agent-skill-check off
../../bin/baml test --agent-skill-check off
```

## Calling From Clojure

The module is plain BAML. For a JVM caller, add a `[generator.java_client]`
section to `baml.toml`, generate the Java SDK, and put
`com.boundaryml:baml-bridge` plus the platform `natives-*` jar on the classpath.
The narrowest bridge is the two JSON wrappers: `relay_invoke_json` returns a JSON
`RelayResult`, and `relay_invoke_stream_json` forwards JSON
`RelayStreamEvent` strings.

For Jolt, the same two JSON functions are the intended seam; the Jolt/JVM
adapter is a later caller-side task. The relay is intentionally not wired into
the Clojure server yet and has no HTTP dependency.
