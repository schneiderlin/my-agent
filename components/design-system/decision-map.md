# Decision Map

Canonical decisions:

- [Web Design System](../../docs/decisions/design-system.md)
  Affects: static tokens, scoped CSS properties and `interface.controls`.

- [UI Behavior Comes From ui-sdk](../../docs/decisions/ui-sdk-behaviors.md)
  Affects: shared controls delegate interaction to `re-frame-component`.

- [Shared Modules Carry No Presentation](../../docs/decisions/shared-modules-carry-no-presentation.md)
  Affects: keep common theme machinery here. Feature views belong to each
  visual system's UI brick.
