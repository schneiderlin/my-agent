# Decision Map

Canonical decisions:

- [My Agent Chat Links](../../docs/decisions/my-agent-chat-links.md)
  Affects: system-browser and validated workspace-path opening are explicit
  native actions rather than browser navigation side effects.

- [My-Agent BAML Server / Runner Boundary](../../docs/decisions/my-agent-baml-server-runner.md)
  Affects: the native Runner state and command vocabulary are one shared,
  platform-neutral contract consumed by the Jolt host, bundled bootstrap UI,
  and Server-delivered UI. Cocoa and Win32 implement the same native ABI while
  retaining platform-specific lifecycle and OS integration.

  This brick is that state: `model` holds where it starts and every transition
  one host event makes to it, `interface` holds the enums a screen may show, the
  selector per thing a screen shows, and the commands a UI may send back.
