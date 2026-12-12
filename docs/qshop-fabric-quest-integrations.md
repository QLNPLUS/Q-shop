# Fabric 1.20.1: optional quest and stage integrations

This guide describes the Fabric 1.20.1 bridge shipped in the QShop 2.3.1 patch and kept in 2.3.2 development builds. The older 2.3.0 Fabric JAR predates it. Fabric 1.21.1 and 26.1.2 have their own FTB bridge, but no KubeJS stage provider; see the [support matrix](qshop-support-matrix.md). Neither FTB nor KubeJS is required for an ordinary QShop or Requester installation. Use actual Fabric versions of the providers and their own required dependencies; Forge JARs cannot be substituted.

| Feature | Source of truth | If unavailable |
| --- | --- | --- |
| A shop tab or entry with `requiredQuests` | Current FTB Teams effective team and FTB Quests completion for that team on this server | Locked. Unknown quest IDs are not permissions. |
| `requiredStages` while the player is online | The installed KubeJS player's active stages backend | Locked. The Fabric adapter does not read Forge GameStages data. |
| Requester, offline owner with quest gates | The same live FTB team and quest data, read again each execution, without creating a team record | Keep configuration; do not spend or produce anything. |
| Requester, offline owner with a stage gate | No authoritative offline KubeJS stage API (a pack can override its backend) | Pause this offer until eligibility can be checked. Ungated offline offers are unaffected. |

`showWhenRequirementsNotMet` controls **display**, not permission. A visible locked entry cannot be purchased. With a synchronized FTB client, the tooltip can show real quest titles and a click on a locked tab/entry can open the book. Missing client data falls back to IDs instead of bypassing requirements. The Requester picker rechecks both its viewer and its owner and never exposes hidden quest details.

With FTB Quests installed, the FTB editor offers the task and reward types **`qshop:money`**:
- Task: set `currency` and `value`. Submitting consumes up to the wallet's whole balance and remaining target; progress is added only if the debit succeeds.
- Reward: set `currency`, `value` and optionally `random_bonus` (inclusive). Claiming credits the same QShop wallet. Blank currency uses the configured default.

Development compile versions: FTB Quests 2001.4.22, FTB Library 2001.2.13, FTB Teams 2001.3.1 and KubeJS 2001.6.5-build.14. Build from `platforms/fabric-1.20.1` with JDK 17 and the target's `gradlew build`. Providers are not bundled.

## Rechecking a pack

1. Start a fresh isolated world with Fabric API + QShop only. Verify an ordinary offer works and a quest-gated offer doesn't.
2. Enable the real FTB Fabric dependencies, define a quest and put its ID on a tab or entry. Confirm an incomplete player cannot buy; after completion confirm purchase. Reset the quest and verify the next attempt is blocked again.
3. Set up an owned Requester, complete the quest and log the owner out. Check actual wallet, inventory and output changes, including after a server restart. Reset the quest and check that these stop changing, without losing the saved selection.
4. Submit a money task with less than the target, top up and finish; claim a fixed money reward once. Compare actual wallet deltas and task progress (not just notification text). Check a second submission/claim cannot charge/pay beyond the target.
5. Test KubeJS stage grant and revoke online; also check that a stage-gated Requester does not infer permission from an offline save.