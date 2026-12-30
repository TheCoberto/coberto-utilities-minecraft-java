# Coberto's Utilities (Paper plugin)

Server-side version of Coberto's Utilities for Paper servers. Players don't need any mods, and it works for Bedrock players joining through Geyser.

It has **Classes**, **Activity Rewards**, **Loot Crates**, the **Music Selector**, the **Prank Button** and **World Cleanup**, working like the Fabric mod. Money comes from the server economy through [Vault](https://www.spigotmc.org/resources/vault.34315/) (the same balance as `/bal`), so an economy plugin like EssentialsX is needed for Activity Rewards and song prices.

Left out because Paper servers already have plugins for them: gamemode shortcuts and AFK detection (EssentialsX), Mob Money (Jobs), creeper anti-grief and Adventure Zones (WorldGuard).

## Special blocks
Players have no mods, so the Fabric mod's new blocks are vanilla blocks placed from special items. Operators get them with `/utilitiesgive <block> [player] [amount]`:

| Block | Looks like |
| --- | --- |
| `crate` | Barrel, as a wooden loot crate with the server resource pack |
| `spooky_crate` | Carved pumpkin, as a haunted crate with the server resource pack |
| `holiday_crate` | Red concrete, as a wrapped present with the server resource pack |
| `music_selector` | Jukebox |
| `prank_button` | Crimson button |

Change the looks under `blocks` in `config.yml`. Special blocks can't be blown up or moved by pistons. Breaking a Music Selector gives the item back; breaking a crate gives nothing. Only admins (`cobertoutilities.admin`) can break a Prank Button or the block it hangs on, so players who find one out in the world can't take it; water and lava can't wash it away either.

## Classes
Players get one of 15 classes, the same as in the Fabric mod and the Bedrock add-on: Warrior, Acrobat, Ghoul, Pyro, Aquarian, Glider, Paladin, Sentinel, Miner, Tank, Plaguebearer, Bard, Druid, Necromancer and Vampire. One class at a time; it's saved on the player and kept through logging out and dying.

- Class powers are disabled in the `minigames` world: class buffs are cleared there, and class abilities do not trigger. Your class works again when you leave.
- `/class` opens a menu to pick your own class.
- `/setclass <players> <class>` sets anyone's class (`none` removes it). It works from the console, command blocks (`/setclass @p pyro`) and Citizens NPCs: `/npc command add setclass <p> pyro` makes an NPC that turns whoever clicks it into a Pyro.

## Activity Rewards
Players earn Money for every so many minutes they're active. Off by default. The timer pauses while EssentialsX has a player marked AFK.
- `/activity true|false` turns it on or off. With no value it shows the settings.
- `/activityreward <amount> <minutes>` sets the reward (default 100 every 10 minutes).
- `/activitymessage <message>` sets the message. `{amount}`, `{player}`, `{minutes}` and `&` colors work. `reset` goes back to the default.
- `/activitysound <sound>` sets the sound (default `entity.player.levelup`), or `none`.

## Loot Crates
Hide crates around the map for events. Using one pops out random loot and the crate disappears. Finding an Elytra or Heavy Core is announced to everyone. `/crates` lists them in chat; click one to see its loot with each item's chance, then click to change or remove items. Or type:
- `/crates <crate> add <item> <weight> [min] [max]`, `/crates <crate> remove <item>`, `/crates <crate> items <least> <most>`, `/crates <crate> reset`.

Each crate gets its own look with [Coberto's Server Resource Pack](https://github.com/TheCoberto/server-resource-pack): an item display over the block, with custom model data 4501 (Holiday Crate, a wrapped present), 4502 (Crate) or 4503 (Spooky Crate). Bedrock players see it through the GeyserDisplayEntity extension. Crates sparkle when a player is near (`crate_sparkle` in `config.yml`). Set `blocks.holiday_crate: PLAYER_HEAD` for a small present head that needs no pack.

## Music Selector
Players use it to pay and queue a song. It plays like a jukebox, heard only nearby, with a floating "Now Playing" label. Each selector has its own queue; each player waits 2:30 between songs. Operators get Settings, Skip and Stop in the menu, or use `/music` (price, per-song prices, cooldown, queue size, which songs can be queued, and an autoplay loop) and `/musicskip`. The songs are the vanilla music discs.

## Prank Button
Whoever pushes it gets pranked: an anvil shower (the anvils vanish after 15 seconds), a launch into the sky, lightning, a cobweb trap, a killer chicken swarm, fake TNT, a teleport, a scrambled hotbar, spooky darkness, or a random one. The player who placed it (or an operator) sneaks and uses it with an empty hand to change the sign, the prank and its settings in clickable chat, or uses `/prankbutton <x y z> <setting> <value>`. Nothing a prank leaves behind drops anything (killer chickens, their eggs, anvils, cobwebs), so a Prank Button can't be farmed.

## World Cleanup
`/cleanup` clears hostile mobs (zombies, skeletons, creepers, spiders, endermen, slimes, witches, pillagers and more), arrows, XP orbs and dropped items in every world, to cut lag. Everyone sees `[Server] Clearing entities...` and then `[Server] MOBs & dropped items cleared!`. Name-tagged mobs and Citizens NPCs are left alone, and cleared mobs drop nothing. Works from command blocks and the console too, like the World Cleanup mod.

## Kingdom Board (Discord)
Two Discord messages, one for **Factions** and one for **Clans**, that a webhook keeps editing in place, so the channel always shows the current standings. Factions come from the LuckPerms `faction` meta (or the faction's groups); clans from SimpleClans (name, leaders, members, kills, deaths, KDR, bank, allies, rivals, founding date). It checks every 2 minutes and only contacts Discord when something changed. With a thread set, it also posts what changed: faction joins and switches, new and disbanded clans, members joining and leaving, new leaders, alliances and rivalries.

Setup: make a webhook for the channel, run `/kingdomboard webhook <url>` in the console (stored in `kingdom-board-data.yml`, kept out of `kingdom-board.yml` because it's a secret), and pin the two messages. Settings, factions and the events thread are in `kingdom-board.yml`. `/kingdomboard status|refresh|repost|reload` (admin).

## Clan Archive
Keeps a copy of every SimpleClans clan in `clan-archive.yml` (tag, colors, name, description, members with their leader, trusted and rank, ranks, allies, rivals, home, bulletin board, founding date), refreshed every 5 minutes and when the server stops. When a clan disappears it's kept as **deleted**, so it can come back with `/clanrestore`:
- Clans the SimpleClans inactivity purge deleted (it only purges while starting, so clans already gone at the first look after a restart) can be restored by **any** of their members at the time. Clans their players **disbanded** can only be restored by one of their old leaders.
- Whoever restores it leads it; the old leaders come back as leaders too, and every old member who isn't in another clan now is added back with their rank. Alliances and rivalries come back with clans that still exist. The bank starts empty (so a clan can't disband and restore to copy its money), and the founding date stays the same.
- Players who could restore a clan are reminded when they join, with a clickable **[Restore]**. `/clanrestore` lists theirs.
- The Kingdom Board posts "♻️ Clan … is back, restored by …" instead of "New clan".

Staff (`cobertoutilities.admin`): `/clanrestore list`, `/clanrestore <tag> <player>` (restores it with that player as leader, even offline), `/clanrestore forget <tag>`. A clan whose tag changed is followed to its new tag rather than kept as deleted.

## Face Moon
On random nights the moon becomes TheCoberto's face. At dusk the plugin decides if it's a face night and sends Java players `FaceMoonPack.zip` (from the server-resource-pack releases), then removes it at sunrise. Bedrock players get `FaceMoonPack.mcpack` from the plugin folder through Geyser when they join during a face night (Geyser only sends packs at join); ones already online get a rejoin hint.

Each face night also has one **mood**, rolled at dusk (40% good, 30% bad, 30% odd; never the same one twice in a row) and over at sunrise:

| Mood | What it does |
| --- | --- |
| `lucky` | Luck for 20 minutes, and a 25% chance of one more drop from monsters |
| `big_brain` | Double XP from mobs and mining |
| `payday` | Monsters drop $2-6, up to $150 a player each night |
| `witching_hour` | A quarter of the zombies, skeletons, creepers and spiders that spawn are witches, with better drops |
| `all_eyes` | Far more Eyes in the Dark, and more Herobrine |
| `mutant` | Mutant Creepers and Skeleton Kings are 40x as likely, up to 2 extra a night. These creepers don't break blocks |
| `fright` | Once, at a random moment, each player hears a cave noise and gets a few seconds of darkness and nausea. Not announced |
| `tax` | Takes $5 from everyone online and gives it all to one of them |

The BlueMap watch link only brings out the face, without a mood. Moods only reach survival players in the moon's world. Witches, bosses, eyes and frights stay out of safe zones (WorldGuard regions that deny mob spawning), and players can't sleep through those nights (beds, `/sleep` and `/sm sleep`; `can_sleep` in the settings). Sleeping through a good night ends its mood, except Luck, which lasts its 20 minutes. Mobs from spawners give no bonuses, and moon money doesn't count for the Faction War. `all_eyes` and `mutant` need Whispers of the Void 1.2.0. Weights, messages and amounts are under `moods` in `face-moon.yml`. Staff: `/facemoon mood <name|none>` starts one now, bringing the face out if needed; `/facemoon moods on|off`.

Staff (`cobertoutilities.admin`): `/facemoon` shows the settings. `mode random|every|phases`, `chance <percent>`, `gap <nights>`, `every <nights>`, `phases <names...>`, `now`, `stop`, `tonight`, `skip`, `announce <message|none>`, `pack <url> <sha1>`, `on`, `off`, `reload`. Settings are in `face-moon.yml`.

## Market Board (Discord)
The shop's Discord channel, for EconomyShopGUI. A board message a webhook keeps editing: today's trades and totals, most bought and sold items, top traders, spending on server attractions (including Slots and Blackjack wagers/payouts), and the items dynamic pricing has pushed down or up (compared with the prices in the shop files). **New in the Shop** posts go out by themselves when items are added, removed or repriced in the shop files (checked on start and whenever the shop reloads); `/market note <text>` adds your own words on top of the next one, and `/market announce <text>` posts a Shop Announcement. With a thread set, every trade goes to a feed there, gathered into one message a minute; configured Slots jackpots/big wins and natural Blackjack wins also appear in this Transactions feed.

Setup: make a webhook for the channel, run `/market webhook <url>` in the console (stored in `market-board-data.yml`), put the trade thread's ID in `market-board.yml`, and pin the board. EconomyShopGUI is read through its API by name, so it's optional at build and run time.

The Spending today section always shows Blackjack, including zero hands after midnight. Completed or forfeited hands update the hand count, wagers and payouts on the next board refresh.

## Permanent VIP automation

**History:** ran live in 1.27.0 and 1.27.1 (2026-12-03), but was not merged, so releases from 1.28.0 to 1.40.1 left it out. Back since 1.41.0.

Uses **DiscordSRV 1.30.5** and **LuckPerms 5.4** already on the server. No new bot, token or webhook. `vip-sync.yml` defaults to **audit**, with Crobus's guild, VIP, Server Booster and Twitch Subscriber role IDs. In live mode, qualifying once records a permanent entitlement, adds Discord VIP, and adds a permanent, global `vip` parent to the linked Minecraft UUID (Java or Bedrock, including offline players). It never replaces parents or sets a primary group.

- Eligibility is saved even before linking; later subscription/boost expiry does not remove it. Staff-approved Discord VIP is itself an eligibility source: assign that role after verifying a donation. Additional verified-donor role IDs can instead be added to `qualifying-role-ids`; payment verification is not automated.
- Existing **direct, positive, non-expiring, context-free, persistent** Minecraft `vip` parents are grandfathered when their linked Discord member is checked. Temporary, transient, contextual or merely inherited VIP permissions (including staff wildcards) are not treated as lifetime purchases. Existing unlinked Minecraft VIPs are untouched.
- One entitlement binds to one Minecraft UUID; changing the account link holds delivery for staff review instead of granting another rank. Link rewards and DiscordSRV's Minecraft-authoritative faction mappings are untouched. Do **not** put VIP in those mappings or reverse their direction.
- Delivery is event-driven on role additions, guild joins and account links, with full member reconciliation at startup and every five minutes. Errors are explicit in the server log and `/vipsync status`; another scan retries pending delivery. Offline periods cannot reveal expired historical Discord roles: manually verify those supporters and assign Discord VIP.
- `vip-entitlements.properties` is private runtime data, not configuration. It records source, award time, bound UUID and delivery receipt. Back it up alongside LuckPerms and DiscordSRV's account links; never delete/reset it to fix an error. Invalid data fails closed. Binding is atomically saved before a rank is granted; failed receipt writes retry the same UUID. A delivered Minecraft rank deliberately removed by staff is not automatically re-granted. Discord VIP remains the permanent recognition role and is restored while eligibility exists.

### Owner rollout

**Reinstalling after 1.27.0:** the server's `vip-sync.yml` still says `mode: live`, so the plugin would start granting within seconds of startup. Set it to `mode: audit` **before** the restart to preview first. Keep the existing `vip-entitlements.properties`. Roles that were gained and lost while the automation was missing can't be detected, so check those supporters by hand.

1. Back up LuckPerms, DiscordSRV links/config and any existing VIP ledger. Audit current VIPs and historical supporters whose qualifying Discord roles have expired.
2. Upload the reviewed `build/libs/CobertoUtilities-1.41.0.jar` in place of the old CobertoUtilities jar and perform a **normal server restart**, not PlugMan or Bukkit `/reload`. No live server files are changed by the build.
3. Keep `plugins/CobertoUtilities/vip-sync.yml` in `mode: audit`. The existing bot needs **Server Members Intent**, **Manage Roles**, and its top role above the unmanaged VIP role. Twitch manages its own Subscriber role. Check `/vipsync status`, then `/vipsync audit`; per-account proposals/conflicts appear in the console, with no role, rank or entitlement writes.
4. Correct any eligibility/link problems. Verify a Java and a Bedrock link (including offline delivery), an unlinked supporter, existing VIPs and ordinary non-supporters. Keep the existing $1,000 linking reward unchanged.
5. Change only `mode: live`, run `/vipsync reload`, then `/vipsync scan`. Check `/vipsync inspect <discord-id>`, Discord VIP and `lp user <minecraft-uuid> parent info`. Check expiry/unlink does not revoke VIP and a different linked UUID is refused. No second restart is required for mode/config changes.
6. Announce only after those checks. To pause, return to audit and reload; already granted VIP is retained. Rolling back the jar also leaves permanent grants intact; restore/back up the ledger with the matching rank/link state rather than deleting it.

Staff (`cobertoutilities.admin`):
- `/vipsync status` shows mode, saved count and the latest error/readiness state.
- `/vipsync audit` always previews a full scan, even in live mode; `/vipsync scan` uses the configured mode.
- `/vipsync inspect <discord-id>` shows the saved award; `/vipsync reload` validates configuration and ledger again.
- **Account transfer:** inspect the award and verify account ownership; link the intended new Minecraft account. Review the old account's rank and, only if appropriate, explicitly run `lp user <old-uuid> parent remove vip`. Then `/vipsync transfer <discord-id> <new-uuid>` (live mode only). It refuses a mismatched link, an old direct permanent VIP parent still present, or a UUID bound to another entitlement. It never removes ranks itself. The transfer is logged with the staff name and both UUIDs; do not casually transfer VIPs while the old account retains other independent VIP eligibility.

Local regression tests (no Discord credentials, live role changes or server launch):
`.\gradlew.bat test --tests "com.thecoberto.utilities.vip.*" jar --console=plain`

## Chat Toggle
`/chattoggle` (aliases `/deafen`, `/togglechat`; `on`/`off` to set it) hides other players' chat messages from you. It takes you out of the chat event's viewers at HIGHEST priority, so only player chat is hidden: your own messages, `/msg`, broadcasts, staff and event messages aren't chat events and still show. Saved on the player (PersistentDataContainer, `cobertoutilities:chat_hidden`), so it lasts across logins, with a reminder on join.

## Live Notice
Tells everyone online when the Twitch channel in `live-notice.yml` goes live (with a chime), then again every `every-minutes` (10) until the stream ends. It asks decapi.me once a minute, which needs no Twitch key. A failed check says nothing, a dropped connection of under about 5 minutes doesn't count as a new stream, and after a server restart mid-stream players get the reminder, not "just went live". `/livenotice` shows the status, `test` shows both messages only to you, `on`/`off` and `reload` do what they say. When it speaks is decided in `LiveTracker` (tested).

## Permissions
`cobertoutilities.admin` (op by default) for `/utilitiesgive`, `/activity*`, `/crates`, `/music`, `/musicskip`, `/cleanup`, `/kingdomboard`, `/market`, `/livenotice` and changing any Prank Button. `cobertoutilities.classes.admin` (op by default) for `/class` and `/setclass`. `cobertoutilities.clanrestore` (everyone by default) for `/clanrestore`. `cobertoutilities.chattoggle` (everyone by default) for `/chattoggle`.

If another plugin uses the same command name, use the `cobertoutilities:` prefix, like `/cobertoutilities:crates`.

## Build
```
./gradlew build
```
Needs JDK 21 or newer (JDK 25 is fine). The jar ends up in `build/libs/`.
