// Bounded retry policy. Non-streaming uses ai.clients.Retry; streaming keeps
// the full event stream and retries only before any content was emitted.

function relay_retryable_failure(failure: ai.errors.Failure) -> bool {
    match (failure) {
        ai.errors.NetworkFailure => true,
        ai.errors.RateLimited => true,
        _ => false,
    }
}

function relay_retry_client(client: ai.Client) -> ai.clients.Retry {
    ai.clients.Retry.new(
        inner = client,
        max_attempts = 3,
        retry_if = (failure) -> {
            relay_retryable_failure(failure)
        },
        backoff = ai.clients.Backoff.new(initial_ms = 1000, multiplier = 2, max_ms = 10000),
    )
}

class RelayRetryStreamFailure {
    error: ai.errors.InvokeError,
}

type RelayRetryStreamPull = ai.stream.Event | ai.stream.Done | RelayRetryStreamFailure;

class RelayEventRetryStream {
    client: ai.stream.StreamingClient,
    input: ai.ModelTurnInput,
    remaining: int,
    backoff: ai.clients.Backoff,
    stream: ai.stream.TurnStream?,
    emitted: bool,
    child_turns: ai.ModelTurn[],
}

function relay_event_retry_next(state: RelayEventRetryStream) -> ai.stream.Event[] | ai.stream.Done {
    while (true) {
        let pulled: RelayRetryStreamPull = {
            let stream = state.stream ?? state.client.invoke_stream(state.input);
            state.stream = stream;
            let event = stream.next_event();
            if (event is ai.stream.TurnDone || event is ai.stream.Done) {
                state.child_turns.push(stream.final_turn());
            }
            event
        } catch_all (e) {
            _ => RelayRetryStreamFailure { error: ai.errors.normalize_invoke(e) }
        };
        if let failed: RelayRetryStreamFailure = pulled {
            let retryable: ai.clients.Retryable? = match (failed.error) {
                let failure: ai.errors.Failure if relay_retryable_failure(failure) => failure,
                let timeout: baml.errors.Timeout => timeout,
                _ => null,
            };
            if (!state.emitted && state.remaining > 1 && retryable != null) {
                if let stream: ai.stream.TurnStream = state.stream {
                    stream.close();
                }
                let attempt = 4 - state.remaining;
                let cause = retryable ?? baml.sys.panic("Missing retry cause");
                baml.sys.sleep(
                    baml.time.Duration.from_milliseconds(state.backoff.delay_ms(attempt, cause)),
                );
                state.remaining -= 1;
                state.stream = null;
                continue;
            }
            throw failed.error;
        }
        return match (pulled) {
            let done: ai.stream.Done => done,
            let event: ai.stream.Event => {
                state.emitted = true;
                [event]
            },
        };
    }
}

function relay_event_retry_stream(
    client: ai.stream.StreamingClient,
    input: ai.ModelTurnInput,
) -> ai.stream.TurnStream {
    let state = RelayEventRetryStream {
        client: client,
        input: input,
        remaining: 3,
        backoff: ai.clients.Backoff.new(initial_ms = 1000, multiplier = 2, max_ms = 10000),
        stream: null,
        emitted: false,
        child_turns: [],
    };
    let stream = ai.stream.TurnStream.from_event_source(
        () -> {
            relay_event_retry_next(state)
        },
        close = () -> {
            if let stream: ai.stream.TurnStream = state.stream {
                stream.close();
            }
            null
        },
    );
    stream._child_turns = state.child_turns;
    stream
}
