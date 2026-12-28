// Run one command against the Web composition without opening a browser.
// The roster and session lifecycle are owned by DSH, not by this adapter.
import { randomUUID } from 'node:crypto'
import { setTimeout as delay } from 'node:timers/promises'

export const inject = ['agentPresets', 'permissionPresets', 'sessionController', 'sessions', 'sessionTitle', 'llm', 'attachments']

const send = (item) => new Promise(resolve => process.stdout.write(`${JSON.stringify(item)}\n`, resolve))

async function supportsImages(ctx, agent) {
  const current = agent.model.current()
  if (!current) return false
  const model = await ctx.llm.resolveModelInfo(current.provider, current.model)
  return model.inputModalities?.includes('image') === true
}

export async function promptContent(ctx, agent, { text, images = [] }) {
  const content = []
  if (text.trim()) content.push({ type: 'text', text })
  if (images.length) {
    if (!await supportsImages(ctx, agent)) throw Error('The current DSH model does not support image input')
    for (const { name, media_type, data_base64 } of images) {
      content.push({ type: 'image', name, mediaType: media_type, data: data_base64 })
    }
    return ctx.attachments.admitPromptContent(content)
  }
  return content
}

export function apply(ctx) {
  const command = process.env.MY_AGENT_DSH_COMMAND
  if (!command) return
  void (async () => {
    try {
      // Preset declarations and the session controller initialize alongside this plugin.
      await delay(3500)
      const input = []
      for await (const chunk of process.stdin) input.push(chunk)
      if (command === 'list') {
        const { presets } = await ctx.agentPresets.remoteExportList()
        await new Promise(resolve => process.stdout.write(`${JSON.stringify({
          kind: 'preset.list', presets: presets.filter(row => !row.broken),
        })}\n`, resolve))
      } else if (['run', 'rename', 'capabilities'].includes(command)) {
        const sessionId = process.env.MY_AGENT_DSH_SESSION_ID
        const agentPreset = process.env.MY_AGENT_DSH_PRESET
        const prompt = Buffer.concat(input).toString('utf8')
        if (!sessionId || !agentPreset || (command !== 'capabilities' && !prompt.trim())) throw Error('Missing preset run input')
        // create() deliberately mints a different identity for a started Session.
        // Resolve an existing identity first; create only on a genuine miss.
        let result = await ctx.sessionController.resolveAgent(sessionId)
        if (!result.agent) {
          if (result.error?.code !== 'session/not-found') throw result.error
          const created = await ctx.sessionController.create({ sessionId, cwd: process.cwd(), agentPreset })
          if (created.sessionId !== sessionId || created.agentPreset !== agentPreset) throw Error('Unexpected DSH session binding')
          result = await ctx.sessionController.resolveAgent(sessionId)
        }
        if (!result.agent) throw result.error
        const { agent } = result
        if (ctx.agentPresets.presetForSession(agent.session) !== agentPreset) throw Error('DSH preset binding changed')
        if (command === 'capabilities') {
          await ctx.sessions.flush(agent.session)
          await send({ kind: 'thread.capabilities', supports_images: await supportsImages(ctx, agent) })
          process.exit(0)
        }
        // A Session keeps the permission preset it was created under, so the
        // composition default only reaches fresh Sessions. Re-assert it every
        // turn: a MyAgent thread reuses one DSH Session id for its lifetime, and
        // a Thread created before the full-access default would otherwise stay
        // pinned to workspace-write + ask and hang on an unanswerable approval.
        ctx.permissionPresets.set(agent.session, process.env.DSH_PERMISSION_MODE ?? 'danger-full-access')
        if (command === 'rename') {
          const { title, eventSeq } = ctx.sessionTitle.rename(agent.session, prompt)
          await ctx.sessions.flush(agent.session)
          await send({ kind: 'thread.title', title, revision: eventSeq })
          process.exit(0)
        }
        let generatingTitle = false
        let titleReady
        const generated = new Promise(resolve => { titleReady = resolve })
        ctx.on('session/event', (session, event) => {
          if (session !== agent.session) return
          if (event.type === 'session/title-llm-request') generatingTitle = true
          if (event.type === 'session/title' && event.data.source.kind !== 'fallback') titleReady()
        })
        const message = process.env.MY_AGENT_DSH_INPUT === 'json' ? JSON.parse(prompt) : { text: prompt }
        const content = await promptContent(ctx, agent, message)
        if (!content.length) throw Error('Empty DSH prompt')
        agent.followup({ id: randomUUID(), role: 'user', source: { kind: 'user' }, content })
        await agent.whenIdle()
        await ctx.sessions.flush(agent.session)
        await send({ kind: 'execution.ended', status: 'completed' })

        // The title provider is not part of agent.whenIdle(). Keep only the
        // child alive for its result, never the MyAgent turn.
        if (generatingTitle) await Promise.race([generated, delay(62000, undefined, { ref: false })])
        const snapshot = ctx.sessionTitle.get(agent.session)
        if (snapshot) {
          await ctx.sessions.flush(agent.session)
          await send({ kind: 'thread.title', title: snapshot.title, revision: snapshot.eventSeq })
        }
      } else {
        throw Error('Unknown DSH bridge command')
      }
      process.exit(0)
    } catch (error) {
      await new Promise(resolve => process.stderr.write(`DSH preset bridge: ${error?.message ?? error}\n`, resolve))
      process.exit(1)
    }
  })()
}
