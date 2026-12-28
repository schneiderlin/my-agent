// DSH-side observer. Keep this in the Harness process: the built-in ACP and
// SDK transports do not provide the live assistant stream.
import { randomUUID } from 'node:crypto'
import { createServer } from 'node:http'

export const name = 'myagent-stream-bridge'
export const inject = ['agents']

export function apply(ctx, { sessionId } = {}) {
  const send = (item) => process.stdout.write(`${JSON.stringify(item)}\n`)
  const observer = observeAssistant(send)
  let primary
  const steering = new Set()
  ctx.on('agent/assistant-stream', ({ agent, frame }) => {
    if ((sessionId ? agent === ctx.agents.get(sessionId) : agent.session.requestHeader().origin !== 'subagent')) {
      primary = agent
      observer(agent, frame)
    }
  })
  const observeTool = observeTools(send)
  ctx.on('session/event', (session, event) => {
    if (session !== primary?.session) return
    observeTool(event)
    if (event.type === 'user/message' && steering.delete(event.data.id)) {
      send({ kind: 'item.final', item_id: event.data.id, role: 'user', text: event.data.content[0].text })
    }
  })
  const token = process.env.MY_AGENT_DSH_STEER_TOKEN
  if (!token) return
  delete process.env.MY_AGENT_DSH_STEER_TOKEN
  const server = createServer({ requestTimeout: 5000 }, (req, res) => {
    const finish = (status) => res.writeHead(status).end()
    if (req.method !== 'POST' || req.url !== '/steer' || req.headers.authorization !== `Bearer ${token}`) {
      finish(404)
      return
    }
    const chunks = []
    let bytes = 0
    req.on('data', (chunk) => {
      bytes += chunk.length
      if (bytes > 65536) req.destroy()
      else chunks.push(chunk)
    })
    req.on('end', () => {
      const text = Buffer.concat(chunks).toString('utf8')
      if (!text.trim()) return finish(422)
      // Native steer wakes an idle agent, which would incorrectly start a new turn.
      if (primary?.status !== 'running') return finish(409)
      const id = randomUUID()
      steering.add(id)
      primary.steer({ id, role: 'user', source: { kind: 'user' }, content: [{ type: 'text', text }] })
      finish(202)
    })
  })
  server.listen(0, '127.0.0.1', () => send({ kind: 'steer.ready', port: server.address().port }))
  server.unref()
  ctx.on('dispose', () => server.close())
}

// Only committed session events describe actual tool invocations. Finals carry
// the call again so a missed live report cannot prevent a completed card.
export function observeTools(send) {
  const calls = new Map()
  const preview = (s) => s.length > 16384 ? `${s.slice(0, 16384)}\n[truncated]` : s
  return ({ type, data }) => {
    if (type === 'tool/call') {
      const call = { role: 'tool', item_id: `tool:${data.callId}`, call_id: data.callId,
        name: data.name, arguments: preview(data.arguments) }
      calls.set(data.callId, call)
      send({ ...call, kind: 'item.open' })
    } else if (type === 'tool/result') {
      const { toolCallId, content, isError } = data.message
      const call = calls.get(toolCallId)
      if (!call) return
      calls.delete(toolCallId)
      const text = content.map(block => block.type === 'text' ? block.text : `[${block.type}]`).join('\n')
      send({ ...call, kind: 'item.final', text: preview(text), success: !isError })
    }
  }
}

// A DSH attempt has exactly one settlement. The end frame refers to the
// authoritative session log; never assemble a final from the preview.
export function observeAssistant(send) {
  const active = new Map()
  return (agent, frame) => {
    const id = String(frame.attemptId)
    if (frame.type === 'start') {
      active.set(id, 0)
      return
    }
    const offset = active.get(id)
    if (offset === undefined) return
    if (frame.type === 'chunk') {
      const { chunk } = frame
      if (chunk.type === 'text-delta' && chunk.text !== '') {
        // UTF-16 code units, matching String.length on Node and the JVM.
        active.set(id, offset + chunk.text.length)
        send({ kind: 'item.delta', item_id: id, offset, text: chunk.text })
      }
    } else if (frame.type === 'end') {
      active.delete(id)
      const { outcome } = frame
      if (outcome.kind === 'committed' && outcome.eventType === 'assistant/message') {
        const event = agent.session.eventAt(outcome.seq)
        if (event?.type !== 'assistant/message') throw new Error('Missing committed assistant message')
        const usage = event.data.usage
        if (usage) {
          const { inputTokens, outputTokens, cacheReadTokens = 0, cacheWriteTokens = 0 } = usage
          if ([inputTokens, outputTokens, cacheReadTokens, cacheWriteTokens].every(n => Number.isSafeInteger(n) && n >= 0)) {
            const input = inputTokens + cacheReadTokens + cacheWriteTokens
            if (Number.isSafeInteger(input)) {
              send({ kind: 'request.usage', item_id: String(outcome.seq),
                input_tokens: input, output_tokens: outputTokens, cached_input_tokens: cacheReadTokens })
            }
          }
        }
        const text = event.data.message.content.filter((block) => block.type === 'text')
          .map((block) => block.text).join('')
        if (text !== '') {
          send({ kind: 'item.final', item_id: id, text })
          return
        }
      }
      if (offset > 0) send({ kind: 'item.discard', item_id: id })
    }
  }
}
