# GlassTavern plugins (1.5.0)

## What is supported
- **Built-in plugins** (Kotlin, compiled into the app): Notes, Coin Flip, Devil's Deal, Story Summary, Message statistics.
- **Manifest plugins** (JSON, imported in Plugins tab → "+"): metadata + settings only. **No downloaded code is ever executed.**
  Executable third-party plugins are not supported; to add behavior, add a built-in plugin in source (see `examples/ExamplePlugin.kt.txt`).

## Metadata
`id` (unique, lowercase, dots: `author.my-plugin`, validated by `PluginRegistry.validId`), `name`, `version`, `author`, `description`.

## Configuration schema
`settings`: list of `{key, title, type, default, options}`; `type` = `toggle | text | number | choice`. Values are stored as strings.
Reset restores defaults but keeps the enabled flag, statistics (`stat.*`) and plugin data (notes, history, summaries, custom consequences).

## Lifecycle
Disabled by default. Enable/disable: `VM.setPluginEnabled` (disabling clears the plugin's pending data). A disabled plugin never runs hooks,
never adds prompt text, and its composer button is hidden. Removing a manifest plugin deletes its manifest and settings.

## Prompt integration
Plugins never edit the user's text. At send time `PluginHooks.consume` turns pending selections into `Message.inject` (`MsgInject`).
`PluginHooks.injects` passes only the last user message's injections to `Prompt.assemble` (same path as Author's Notes: dedupe, context limit, preview).
Pending results live in memory only, are bound to a chat id, expire after 30 minutes and are consumed exactly once.

## Persistent storage
`AppData.plugins[id]` (enabled, settings, `uses`, `stat.*`), plus plugin data in `AppData`/`Chat` (notes, coinHistory, devilHistory, devilCustom, `Chat.summary`).
Activity per day: `AppData.activity`. Errors: `filesDir/plugin-errors.json` (max 50, secrets redacted, clearable).

## Error isolation
Wrap plugin code in `PluginHooks.safe(id, fallback) { }`: exceptions are logged to `PluginHealth` with the plugin id and never reach other plugins or crash the app.

## UI panels
`PluginRegistry.registerPanel(id, replacesSettings) { Composable }` adds a panel in the plugin manager; composer buttons are drawn in `ComposerToolButtons`.
`registerBuiltIn(manifest) { ctx, message, text -> ... }` draws under messages.
