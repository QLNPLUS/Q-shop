# Optional Bubble business notices

QShop keeps the same Minecraft system message or action bar for each notice. The server does not load Bubble classes, check the player's mod list, or send a new payload. Without Bubble the original message is still visible.

The shared envelope is an empty, unstyled component. Its first sibling is another empty component with only the insertion value `bubbleanyway.notice.v1/qshop/<random UUID>`; its second sibling is the original localized component (including its arguments, formatting and siblings). Insertion belongs only to that invisible marker, **not** the root or the original text. Mark only player-facing trade feedback after its existing config gate, not commands, logs, chat, or arbitrary text. If two output channels deliver the same logical event, reuse its marker. QShop's own trade config currently selects one of the two.

Local-only shop editor failures have no network packet. The client can offer those to Bubble's optional public method first. Only a positive acknowledgement replaces native display; if the provider is absent, disabled, incompatible or fails, the identical original component is passed to the existing local handler once. There is no UI Lib or Bubble dependency on the QShop server.

From any platform project, `gradlew verifyBusinessNotices` runs two isolated JVM checks with real Minecraft components: no optional provider, and a test-only provider that accepts, declines or throws. The fake provider is never part of a production source set. End-to-end game testing is separate and should use a disposable world with actual QShop, player and client feedback, not player chat or a server-broadcast imitation.
