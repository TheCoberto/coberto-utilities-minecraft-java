# Changelog

Fabric mod versions (0.x) and the Paper plugin (`paper-plugin/`, "Paper x.y") are listed together, newest first.

## Paper 1.43.4
- **Leaderboard: bigger headings.** Richest, Player Kills, Best KDR and the other categories have large headings, one below the other on every device.

## Paper 1.43.3
- **Event History board: the current Faction War fits a phone.** Shorter title, each faction's score on its own short line, and the Control Points marked with the color of whoever holds them. `/event` in chat is unchanged.
- **Leaderboard: more space.** A blank line between players and jobs, and a gap after each section.
- **Kingdom Board: more space.** Faction and clan members are listed one per line with the count on top, clan details are on separate lines, and there is a gap after each section. On a computer the factions sit side by side.

## Paper 1.43.2
- **Event History board: easier to read on a phone.** Each event has its result on its own line and a gap before the next one; events nobody scored in are one small line. A player who took several stars is named once (×2). It shows the last 6 events.
- Faction War records: one item per line, with the top 3 for wars won and only the leader of each category.
- Leaderboard: the jobs share one "Best in each job" section with the #1 of each, instead of a section per job. Categories with nobody in them are left out, and the totals are one per line. New installs show the top 3 (`top` in leaderboard.yml).
- Market Board: shorter lines, lists with nothing in them are left out, and an empty stall is one small line. New installs list 5 price moves (`price-moves` in market-board.yml).

## Paper 1.43.1
- **Face Moon: the watch link only shows the face.** Having the web map open through the watch link no longer starts a mood; those are for real face nights and `/facemoon mood`. If a real face night or a chosen mood starts while the map is open, closing the map doesn't end it.
- Fixed: after a restart, a face brought out by the watch link stayed until sunrise even with the map closed.

## Paper 1.43.0
- **Face Moon moods (new).** Each face night the moon is in one of eight moods until sunrise. Good: Luck and better drops, double XP, or monsters that drop money. Bad: many more witches, far more Eyes and Herobrine, better odds of a Mutant Creeper or Skeleton King, or a fright. Odd: the Moon Tax takes $5 from everyone and gives it all to one player.
- You can't sleep through a bad one, safe zones and minigames are left alone, and moon money doesn't count for the Faction War.
- Staff: `/facemoon mood <name|none>` starts one now, `/facemoon moods on|off`. Odds, messages and amounts are in face-moon.yml. The Eyes and Mutant moods need Whispers of the Void 1.2.0.

## Paper 1.42.0
- **Live Notice (new).** When the Twitch channel goes live, everyone online gets a chat message with the address and a chime, then a quieter reminder every 10 minutes until the stream ends. Staff: `/livenotice [status|on|off|test|reload]` (`cobertoutilities.admin`); the channel, wording, sound and minutes are in live-notice.yml. It checks once a minute through decapi.me, so no Twitch key is needed.

## Paper 1.41.0
- **Permanent VIP automation is back.** Delivery through the existing DiscordSRV bot: Booster, Twitch Subscriber or staff-approved Discord VIP eligibility is retained before linking, then delivered once to one linked Minecraft account. Ending support or unlinking never removes VIP. Existing direct permanent Minecraft VIP memberships can backfill Discord VIP without changing other ranks or primary groups.
- It ran on the server in 1.27.0 and 1.27.1 but was never merged, so every release from 1.28.0 to 1.40.1 left it out. It uses the same `vip-sync.yml` and `vip-entitlements.properties`, so saved awards carry over. A server whose `vip-sync.yml` already says `mode: live` starts delivering as soon as it starts; new installs start in audit mode.

## Paper 1.40.1
- **Snowfall: animals can't jump fences any more.** Snow now piles up to 2 layers instead of 3 (`max-layers` in snowfall.yml, replaces `accumulation-height`). Three layers raise the ground by 0.25 blocks, just enough for a jumping animal to clear a fence. Snow already 3 layers deep is lowered to 2 once per chunk, as chunks load.
- **Snowfall: no snow on parkour courses.** Snow never settles on built blocks inside the `snow-free` boxes in snowfall.yml (default: Puddle, Deep End and Fred), and snow already there is cleared. Ground and leaves inside the boxes still get snow.

## Paper 1.40.0
- **Minigame Tournament: playing alone counts.** Thimble, Archery, Snake, Block Party, TNT Run and Mob Arena are now ranked by the best score in the hour (reported by Skript with `/weeklyevent score <player> <score> <game>`), so a solo round can win. Each has a minimum score (`tournament.min-scores`). Before, only wins against other players counted, and quiet weeks ended with "nobody scored".
- Games that need opponents still go by wins, but are only picked when at least `versus-min-online` players (default 4) were online at once during the last tournament. The announcement says when a game needs an opponent.

## Paper 1.39.1
- **Faction War: gambling and Parkour prizes no longer count as money earned.** Slots and Blackjack payouts (returned bets too) and Parkour prizes are left out of the war score and the all-time records. Before, a $15,000 Blackjack bet that hit a natural counted as $37,500 earned. Money from jobs and sales in the same moment still counts.

## Paper 1.39.0
- **Snowfall (new).** `/snowfall on` brings winter to the temperate biomes of the main world (plains, forests, taigas, windswept hills, swamps, rivers, beaches...; the list is in snowfall.yml), like the Bedrock add-on. It writes a small datapack, built from the server's own vanilla biome files, that makes those biomes cold: after a restart, snow really falls there and piles up (`accumulation-height`, default 3 layers). Ice never forms in those biomes while it's on, so rivers and ponds stay open. `/snowfall off` removes the datapack (restart again) and starts the Thaw: for `thaw-days` (default 7), snow layers open to the sky in those biomes melt bit by bit near players. Full snow blocks, ice you placed, and anything under a roof are left alone. Java players see the snow falling; Bedrock players (Geyser) may still see rain, but the snow piles up for them too. Staff: `/snowfall [status|on|off|thaw [on|off]]` (`cobertoutilities.snowfall`, op).

## Paper 1.38.3
- Prank button "Lightning strike" no longer strikes lightning: it plays thunder and a burst of sparks at the player instead, so it does no damage, starts no fire and can't give the lightning advancement.

## Paper 1.38.2
- Event History board: the Coming Up embeds no longer put a 📅 in front of each event's own icon.

## Paper 1.38.1
- **Event History board: one embed per section.** The board in #events is still one message (edited in place), but the Event History, the Faction War records and each Coming Up event now get their own embed, so they are easier to read.

## Paper 1.38.0
- **Crate Drop: crates stay away from bases and protected areas.** Crates are no longer hidden in or within `claim-buffer` blocks (default 20) of a claim, or of a WorldGuard region (faction HQs, the Market, arenas...), so nobody gets crates on their doorstep. Regions in `allowed-regions` (default spawn, practice_arena, practice_bridge) are still fine. Crates now land 150 to 600 blocks from The Oasis on the live server (was 1500).

## Paper 1.37.1
- **Fixed: `/market sticky` showed `\n` as text.** Line breaks written as `\n` are now real line breaks, as in `/market announce`.

## Paper 1.37.0
- **Market Board: messages that are posted once and then edited.** New `/market sticky <name> <text>`: the first time it posts a message in the market channel, and every time after that it edits that same message (one per name; a deleted one is posted again). The server's NPC shops use it for their daily stock, which used to be a new post per shop every day.

## Paper 1.36.0
- **Crates show their name when you look at them.** Look at a Crate, Spooky Crate or Holiday Crate from up to 6 blocks away and its name floats over it, in the crate's colour, like the names of the Oasis animals. Only the player looking sees it. The name is a text display that isn't saved: it appears when somebody looks and is removed when nobody does.

## Paper 1.35.0
- **Faction War: Control Point time goes to whoever captured the point.** The Fighters in the ring when a point is captured now earn its time for every second their faction holds it, even after they leave. Before, a player only earned time while standing in the ring of a point their faction already held, so capturing all three points and holding them all week could show as a few seconds. Teammates still earn time for the seconds they stand in a held point's ring. The capturers are saved with the war (`capturers` in weekly-event-data.yml), so restarts don't lose them. The faction's own total is unchanged.

## Paper 1.34.0
- **Crates and Spooky Crates get their own look too.** With the server resource pack (1.5.0; Bedrock pack 1.7.0) the Crate is a wooden loot crate and the Spooky Crate a haunted one, shown over the barrel or carved pumpkin the same way as the Holiday Crate (custom model data 4502 and 4503). Crates already placed get the look by themselves.
- Every crate sparkles when a player is within 24 blocks: orange sparks on a Crate, blue soul flames on a Spooky Crate, white sparkles on a Holiday Crate. `crate_sparkle: false` in config.yml turns it off (it replaces `holiday_crate_sparkle`, which still works).

## Paper 1.33.0
- **Holiday Crate: a wrapped present.** The Holiday Crate is now a full block (red concrete by default) with the server resource pack's present look over it, the same way the Beverages machines and the Slot Machine get theirs (custom model data 4501; server resource pack 1.4.0, Bedrock pack 1.6.0 with GeyserDisplayEntity). Without the pack it's the plain block. Holiday Crates already placed as present heads change over by themselves; `blocks.holiday_crate: PLAYER_HEAD` in config.yml keeps the old head.
- Holiday Crates sparkle softly when a player is within 24 blocks, so they stand out. `holiday_crate_sparkle: false` in config.yml turns it off.

## Paper 1.32.0
- **Black Market: the Stolen Key.** On some nights (`stolen_key.chance` in black-market.yml, default 40%) Shady Pete's menu has a Stolen Key in its own slot under the goods. It has its own count (`stock`, default 5 a night) and a per-player limit (`per_player`, default 2), never takes the place of a good and is never swapped for dirt. Buying one takes `price` (default $1,500) and runs `command` from the console with `{player}` as the buyer (default: a PhoenixCrates key for the `lockbox` crate). `state.key.out` in the file says whether tonight is a key night, for server scripts that place the lockbox. Staff: `/blackmarket key <on|off>` for tonight; `/blackmarket status` shows it. `stolen_key.enabled: false` turns it off.

## Paper 1.31.0
- **Faction War records.** Wars won per faction and every player's all-time totals (wars played and won, kills, money earned, Control Point time, service, category stars, prize money) are kept for good in `faction-war-stats.yml`. `/event records` shows them, the Discord Event History board gets a **Faction War records** field, and the file's `board` lines feed the board at The Oasis.
- **Reward receipts.** When a war ends, each player gets their own chat message listing exactly what they received (place prize, category bonus, Winner's Club access) and the total added to their balance. Players who were offline get it the next time they log in.
- **Who got what.** When a war ends, a second post in the Event Updates thread lists every paid player by faction with their total and any bonus, and `/event results` shows the same for the last war.
- The Faction War announcement now says the winning faction gets into the Winner's Club.

## Paper 1.30.0
- **Market Board: Player Stalls.** A new field lists the Market District stalls, their owners and what each sells, read from `stall-listings.yml` in the plugin folder (the server writes it). With no stalls it invites players to claim one (no fees, unlike the Auction House). `show-stalls` in market-board.yml.
- **Black Market: quiet mode.** `announce` in black-market.yml (`/blackmarket announce <on|off>`): off stops the chat messages when Shady Pete appears (with the hint) and leaves, so players find him, hear about him, or check `/bm`.

## Paper 1.29.1
- Leaderboard: players who haven't joined in `inactive-days` (default 90) are left off.

## Paper 1.29.0
- The Event History board and `/event` can list events that run somewhere else (`other-events` in `weekly-event.yml`): a title, a first date, how often it repeats and how long it lasts. The Legacy Worlds vote is the first: it shows when it opens, then as ON NOW until the world changes.

## Paper 1.28.0
- `/chattoggle` (also `/deafen`) hides other players' chat messages from you, and turns them back on. Private messages, announcements and event messages still show. It stays on across logins, with a reminder when you join.

## Paper 1.27.1
- Minigame Tournament and Race Night choose a different game from the previous week. The tournament can also pick races, ranked by fastest time.

## Paper 1.26.15
- Blackjack wagers and payouts have their own Spending today category, visible even before the first hand of the day. Completed and forfeited hands count toward `/spending`; natural Blackjack wins can appear in the Transactions feed.

## Paper 1.26.14
- The Discord Kingdom Leaderboard now includes the top five players in each Jobs Reborn profession, ranked by level with progress toward the next level breaking ties. It refreshes with the rest of the embed.
- Shady Pete's location clues are clearer in chat, and admins can edit them with `/blackmarket sethint`.

## Paper 1.26.13
- Black Market stock adds the Fugitive's Tonic (Speed II and brief invisibility, followed by glowing and slowness) and the rare Stolen Totem.

## Paper 1.26.12
- Class potion effects and abilities are disabled in the `minigames` world; they return when players leave.

## Paper 1.26.11
- Faction War money counts tagged Parkour prizes, but excludes DailyRewards payouts, `/pay` transfers and Essentials `/eco give` or `/eco set` command grants.

## Paper 1.26.10
- Faction War money earned now counts real balance increases after a death; the death-tax deduction itself remains a loss, not earnings.

## Paper 1.26.9
- `/event points` showed each point's coordinates twice (the label already has them).

## Paper 1.26.8
- **`/event me`**: your own Faction War contribution so far (kills, money earned, Control Point time, service) per faction you helped.
- **`/event top`**: the top 5 players in each Faction War category, all factions.
- **`/event points`** for everyone (was staff only): each Control Point's holder (or neutral), coordinates and distance from you; staff still get the build details below.
- Players get tab completion for `me`, `top`, `points` (staff: everything, as before).

## Paper 1.26.7
- **Faction War: money lost at a death that comes back isn't "earned".** DrCrobus's $150 death tax (2026-11-30) was counted as $150.05 money earned for Crimson: the balance went back up after the death and the sampler (every 30 s, counts any increase) saw that as income. The source of the increase wasn't found (no refund in the logs; Graves and Multiverse-Inventories don't touch money). Now `beforeDeath` (lowest priority, before the death tax) remembers the balance, `afterDeath` (a tick after) resets the baseline, and any rise back toward the pre-death balance within 5 minutes isn't counted; both are logged ("Faction War: ... lost ... at a death", "not counting ... going back up after a death") to catch the cause next time.
- `/weeklyevent adjust <player> <faction> <kills|money|service> <+/-amount>`: staff correction of a Faction War row (logged).
- Any single money-earned count of $50 or more is logged with both balance readings and whether the player was dead, to find the 11-30 phantom count (the money never actually came back, so the death guard alone may not catch it).

## Paper 1.26.6
- **Faction War: fourth category, Service** (so Peaceful players can help): 10 per Daily Bounty (Skript: `/weeklyevent service <player> <points> <why>`, from oasis.sk) and 1 per hostile mob killed (`org.bukkit.entity.Enemy`, not from spawners), capped at `faction-war.mob-service-cap` (100) mobs a day per player. Ranked 3/2/1 like the others, with a category bonus; shown in standings, /event, results, the how-it-works text. Saved as its own `war.service` list ("points<tab>player<tab>faction"), so old `war.rows` load unchanged.
- **Faction War countdown:** "begins in 60 seconds" in chat, then a 10-to-1 title countdown with a pling each second; the battle now starts on the exact second (the countdown runs on the 1-second Control Point timer, which also starts the battle; the main tick is only every 30 s).
- **On-screen title and sound for every weekly event moment** (`Host.fanfare()`, for everyone online). Faction War (raid horn): announced, battle begins, daily standings (now also listed in chat), winner or no score. Tournament / Race Night: announced (pling), 15-minute reminder (pling), start (bell), results with the winner (challenge-complete toast). Crate Drop: new crates (level-up).

## Paper 1.26.5
- **Event Updates thread:** `Host.update()` posts to a thread of the #events webhook's channel (`updates-thread-id` in weekly-event-data.yml, set with `/weeklyevent thread <id>`, which posts a test message; `none` clears it; with none set, it posts in the channel as before). Every event post goes there (announcements, reminders, starts, results, daily standings, crate drops), so the channel only holds the Event History board and the schedule never scrolls away.

## Paper 1.26.4
- **Hall of Fame / Winner's Club hook:** when a weekly event ends, each winner is passed to the console command in `weekly-event.yml` `hall-of-fame.command` (default `winnersclub add {player} {event}`, run by the server's `halloffame.sk`): Tournament and Race Night 1st place, the top Crate Drop hunter, and everyone who helped the winning Faction War faction (event `Faction_War_<faction>`). `Host.champion()`.

## Paper 1.26.2
- The Event History board on Discord keeps its "Coming up" part current (crates still hidden, Faction War standings, who holds each Control Point): it's checked every 2 minutes and edited only when something changed. Before, it only updated when an event finished, so it showed "0 crates still hidden" after a drop.

## Paper 1.26.1
- Fixed: `/weeklyevent crates drop` (and the weekly Crate Drop) failed with an error inside block placing. Some random spots were in chunks nobody had explored: looking up the ground generated the chunk on the spot, and placing a crate in the half-made chunk crashed. Crates now only go in land that's already generated (reachable by players anyway), and special blocks are placed without neighbour updates.

## Paper 1.26.0
- **Weekly events** (new `events` package, weekly-event.yml, `/weeklyevent` aka `/event`): four systems, each on its own schedule and each turned on or off with `/weeklyevent <war|crates|tournament|race> on|off`. All post to the #events webhook (@Events ping) and keep an Event History board there (one edited message).
- **Faction War** (`FactionWar`): weekly. Announced at the results time (Saturday 8 PM), 2 days of prep (switching allowed), then the battle until the next results time with faction switching locked (LuckPerms `factions.select`, unlocked again on start if a restart interrupted it). Scored on kills of other factions, money earned (balance going up while online) and seconds holding Control Points; each category ranks the factions 3/2/1. Every player who helped is paid by their faction's place, and the top player in each category gets a bonus. Points stay with the faction they were earned for.
- **Control Points** (`ControlPoint`): three permanent arenas from `control-point.points`, each with a theme (oasis, wild, fortress), built once on the ground (a working beacon whose beam takes the holder's color, pillars and low walls for cover) in permanent WorldGuard regions `cp_<name>` (no breaking, placing, explosions, fire, liquids, ender build). Live during the battle: Fighters only (PlaceholderAPI `pvpmanager_pvp_status`) capture one by outnumbering the others in its ring for 10 seconds. `/weeklyevent points`, `rebuildpoint <name>`.
- **Crate Drop** (`CrateDrop`): weekly. Last week's unopened crates are removed and new ones hidden 150 to 1,500 blocks from The Oasis (solid ground, never in a claim): 6 normal plus 6 seasonal (October Spooky, November Spooky and Holiday, December and January Holiday). Holiday and Spooky Crates count double for the week's top hunter.
- **Minigame Tournament** and **Race Night** (`HourEvent`): 1-hour events on Wednesday and Friday at 8 PM, the game picked each week; scores from Skript (`weeklyevent win`, `weeklyevent time`); top 3 paid.
- **Holiday Crates look like a red present**: a player head with a present texture (Geyser shows it on Bedrock) instead of a snow block. Crates already placed keep their look.
- `ClaimPlaceGuard.claimed()`, `Crates.onOpen`.

## Paper 1.25.0
- **Claim place guard** (new `ClaimPlaceGuard`): a block placement in a GriefPrevention claim the player isn't trusted in is refused before it starts (like RegionPlaceGuard does for WorldGuard), so the server never takes the block out of the hand. Bedrock players could lose blocks there, like at spawn before 1.17.2. A message above the hotbar says "This land is claimed by <owner>. Ask them to /trust you." (admin claims: "This area is protected."), at most every 2 seconds. GriefPrevention is used by reflection (`Claim.allowBuild`), so trust, `/ignoreclaims` and admin rights all still count.
- **Compass Menu: 2 new buttons** after Home: **Players** (`/playermenu`, Skript players_menu.sk: pick an online player, then Teleport to them, Bring them to you or Pay them, with Accept / Deny for teleport requests) and **My Graves** (`/graves`, the Graves plugin's list).
- **`/namehome`** (Set Home Here): saves a home where you stand under a name you type: a form with a text box on Bedrock, the next chat message on Java (hidden from chat; `cancel` to stop, 60 seconds). Runs Essentials `/sethome <name>` as the player, so the home limit still applies. Names are cleaned to letters, numbers, `_` and `-` (16 max). `/namehome <name>` works too.

## Paper 1.24.2
- Fixed (for real): the Game Menu compass's "There's no menu called game/arcade". 1.24.1 still read the menus through isConfigurationSection, which sees the jar's default and then hands back a new empty section. The menus are now read straight from the jar's defaults and the server's config.yml (which wins), and the console lists them on start ("Menus: main, game, arcade").
- **Black Market:** Shady Pete's chunk stays loaded while he's out (plugin chunk ticket, released when he leaves). Spawned with nobody nearby, he wasn't live until a player came by, and the console wrongly said "Another plugin stopped Shady Pete from spawning" (WorldGuard's mob-spawning deny was already overridden for him). He also vanishes properly at dawn now even if nobody is near his spot.

## Paper 1.24.1
- Fixed: `/servermenu game` said "There's no menu called game" (the minigames Game Menu compass). Menus that are only in the jar's config.yml (not the server's) were read as empty.

## Paper 1.24.0
- **Named menus:** `/servermenu [menu] [game]` opens the Compass Menu or a menu from the new `menus` section of config.yml (same buttons; `{game}` and `{Game}` are filled in, and buttons that need a game are hidden without one). Ships with `game` and `arcade`, for the minigames Game Menu compass (Skript game_compass.sk).
- `bedrock_menu.skip_worlds` (minigames): a compass there doesn't open the Compass Menu.

## Paper 1.23.0
- **Spending tracker** (new `Spending`, saved in spending-data.yml): every paid drink (Beverages machines, through Beverages 1.3.0's `BeveragePurchaseEvent`) and song (Music Selectors) is recorded: who, what, where (the WorldGuard area or selector name) and how much.
- `/spending [today|player <name>]` (admin): totals all time or today, by drinks and music, top spenders, best sellers and places.
- `/spendlog <player> <drinks|music|other> <price> <item...>` (admin, for the console): menus record their sales with it, next to their `eco take` (the bartender's Beverage Stand in DeluxeMenus).
- **Slots** (Mystical Slots SlotMachine 1.7.0's `SlotSpinEvent`): every spin counts in `/spending` (bets and money won back) and the board (spins, bet, paid out). Only jackpots and wins of at least `slots.big-win-times-bet` (10) times the bet go in the Transactions feed. Spending saves every 30 seconds and on shutdown.
- **Market Board:** a "🧾 Spending today" section (drinks, songs, top spender; `show-spending`), and each drink or song goes in the Transactions feed ("🎵 DrCrobus queued Sweden at VIP Lounge · $500"), repeats merged.

## Paper 1.22.1
- **Market Board: Shop Updates thread.** New `shop-changes.thread-id` in market-board.yml: "New in the Shop" posts (new, removed and repriced items) and `/market announce` go to that thread instead of the channel. Empty keeps the old behaviour. The board and the Transactions feed are unchanged.

## Paper 1.22.0
- **Compass Menu: 7 new buttons**: Warps (`/warpmenu`), My Faction (`/factionmembers` with no faction: your own faction's members), My Claims (`/claimslist`), Daily Rewards (`/rewards`), Parkour (`/pa joinall`), My Stats (`/stat`) and Report a Player (`/reportmenu`, a player-head picker in the server's `report_menu.sk`).

## Paper 1.21.0
- **Music Selector messages say where:** "DrCrobus queued Sweden in VIP Lounge (#2 in line)", "Now playing Sweden in VIP Lounge (queued by DrCrobus)", and the same for skips and stops. The area is the selector's own name (`/music area <name>` next to it, `auto` to undo), else its WorldGuard region's greeting title (The Oasis, Market District...), else the world's name in `world_areas` in music.yml (`/music worldarea <world> <name|none>`; vip_lounge = VIP Lounge, minigames = Minigames by default).
- New `/utilitiesplace <block> <world> <x> <y> <z>`: put a special block (like a Music Selector) at a spot, from the console.

## Paper 1.20.0
- **Compass Menu: 5 new buttons**: Minigames (`/minigames`), Arcade Mode (`/arcade`), Faction HQ (`/hq`), Market District (`/warp market`) and VIP Lounge (`/viplounge`, only shown to players with `crobus.viplounge`).

## Paper 1.19.0
- **Face Moon watch link:** while TheCoberto has the BlueMap web map open through their watch link, the face moon comes out in game at night (with a "being watched" message), and goes away a minute after the map closes. Staff get the link with `/facemoon watchlink`. It reads BlueMap's webserver log for the link's key (`watch_key`, `watch_log`, `watch_announce` in face-moon.yml).

## Paper 1.18.0
- **Music Selector: 70 more songs.** Every music track in the game without a disc can now be queued: menu, overworld, biome, creative, water, swamp, Nether and End music (Sweden, Aria Math, Subwoofer Lullaby, Wet Hands and the rest). They play through the server resource pack (1.3.0+), which gives each its own sound; players without the pack hear nothing for them, and the menu says so.
- The song menu has pages (Previous / Next) now that there are more than 27 songs.
- Songs added in an update start out allowed and in the autoplay playlist, so staff don't have to turn each one on. Songs staff turned off stay off.
- Fixed: Tears and Lava Chicken (added in Paper 1.4.0) never showed up in a selector whose settings were saved before they existed. They're turned on now too.

## Paper 1.17.2
- Fixed: Bedrock players could still lose a block by trying to place it in a WorldGuard region they can't build in (like spawn), and a shulker box lost that way took its contents with it. The plugin now refuses the placement before it starts (WorldGuard regions, using the WorldGuard API when it's installed), so the server never takes the item out of the hand. Opening chests and pressing buttons in those regions still works.
- The refund for other refused placements (GriefPrevention claims and the rest) now counts the whole inventory and checks again 1, 5 and 20 ticks later, giving back anything that went missing, and logs each refund in the console. Dropping an item, opening a container, crafting, placing a block, dying or leaving stops the checks, so nothing is duplicated.

## Paper 1.17.1
- Fixed: Face Moon couldn't load the Bedrock pack from GitHub (Geyser refuses `.mcpack` links served as `application/octet-stream`). `bedrock_pack_url` can now be a file in the plugin folder, and defaults to `FaceMoonPack.mcpack` there.

## Paper 1.17.0
- **Face Moon** (new): on some nights the moon turns into TheCoberto's face. At dusk the plugin picks whether it's a face night and sends Java players a small resource pack, then takes it away at sunrise. Bedrock players who join during a face night get it too (Geyser only sends packs at join, so Bedrock players already online see it after they rejoin, and are told so in chat).
- Pick how often with `/facemoon mode`: `random` (a chance each night, `/facemoon chance <percent>`, with at least `/facemoon gap <nights>` plain nights between), `every` (`/facemoon every <nights>`), or `phases` (`/facemoon phases full waning_crescent ...`).
- Staff: `/facemoon` shows the settings and tonight's moon. `now` / `stop` turn the face on or off right away, `tonight` / `skip` force the next night, `announce <message|none>` sets the dusk chat message, `pack <url> <sha1>` sets the pack, `on` / `off`, and `reload` after editing `face-moon.yml`.

## Paper 1.16.0
- **Lumberjack unlocks at Woodcutter level 20** (Jobs). It now needs `cobertoutilities.lumberjack`, which is off by default (ops have it); the Woodcutter job grants it from level 20. Without it, trees break one log at a time and `/lumberjack` says how to unlock it.

## Paper 1.15.2
- Fixed: 1.15.1's fix for the Black Market dealer at spots inside spawn protection ran before WorldGuard, which still cancelled him. It now runs last.

## Paper 1.15.1
- Fixed: the Black Market dealer never appeared at spots inside spawn protection (WorldGuard `mob-spawning: deny` cancelled him, but the smoke and chat hint still showed). He now appears there, and the console warns if another plugin still stops him.

## Paper 1.15.0
- **Clan Archive** (new): every clan is saved, so a deleted clan can come back with `/clanrestore`. If the inactivity purge deleted it, any of its old members can restore it and becomes its leader; if its players disbanded it, only an old leader can. Old leaders come back as leaders, and old members who aren't in another clan are added back with their ranks, alliances, rivalries, home and founding date. The bank starts empty.
- Players with a clan they could restore are reminded when they join, with a clickable **[Restore]** button.
- **Kingdom Board** posts "♻️ Clan … is back, restored by …" when a clan is restored.
- Staff: `/clanrestore list`, `/clanrestore <tag> <player>` (works when the player is offline), `/clanrestore forget <tag>`.
- Fixed: the plugin didn't load in 1.14.0 or 1.14.1 (the `/blackmarket` description broke `plugin.yml`).

## Paper 1.14.1
- **Unbreakable Anvil** (new): an anvil for Spawn and other public spots (`/utilitiesgive unbreakable_anvil`). It works like a normal anvil but never chips or breaks from use, doesn't fall, can't be blown up or pushed, and only admins can break it.
- **Compass hint**: switching to a compass in your hotbar shows "Right-click to open the server menu" above the hotbar ("Sneak + right-click" for players with WorldEdit's compass wand).
- **Compass Menu: 8 new buttons**: Random Teleport (`/tpr`), Server Shop (`/shop`), Auction House (`/ah`), Jobs (`/jobs browse`), Richest Players (`/baltop`), Black Market (`/blackmarket`), Clans (`/clan`) and Vein Miner On/Off (`/veinminer`).

## Paper 1.14.0
- **Black Market** (new): **Shady Pete** appears in a puff of smoke at dusk at one of the saved spots (a different one each night, with a hint in chat) and vanishes at sunrise. Right-click him for a shop of 3-4 illegal goods with limited stock for the whole server: Moonshine (with a hangover), the Shiv (Sharpness VI, breaks fast), Smoke Bombs, Mystery Brews, Counterfeit Money and, rarely, a Bootleg Elytra. Sometimes he sells you dirt instead.
- The Shiv and Bootleg Elytra can't be repaired in an anvil or mended.
- `/blackmarket` (`/bm`) tells players where he was last seen. Admin: `addspot <name> <hint>`, `removespot`, `spots`, `open [spot]`, `close`, `status`, `price <item> <dollars>`; settings in `black-market.yml`.

## Paper 1.13.1
- **Compass Menu Factions button** (new): opens the faction menu (`/faction_select`).
- **Compass Menu Home button** now opens a list of your homes (`/homemenu`, a DeluxeMenus menu on the server) instead of teleporting straight to the first one.

## Paper 1.13.0
- **Compass Menu on Java** looks better: buttons sit centered inside a glass frame, with a **Close** button at the bottom and a click sound.
- Hovering a button shows a short description of what it does (the new `description:` per button in `config.yml`, one line or a list).
- `/servermenu` (or `/smenu`) opens the menu without a compass, on Java and Bedrock.
- Buttons can have a `permission:` so only players who have it see them, on both editions.

## Paper 1.12.1
- **Market Board:** New in the Shop posts list every added, removed and repriced item instead of cutting off with "…and N more". Long lists carry on in extra fields, and in extra messages if they need to.

## Paper 1.12.0
- **Leaderboard** (new): a Discord channel with one message that keeps itself up to date, showing the top 5 players in 💰 Richest, ⚔️ Player Kills, 🎯 Best KDR, 💀 Most Deaths, 🏡 Claim Blocks, ⏱️ Playtime, 🧟 Mob Kills, 🏃 Distance Traveled and 🎣 Fish Caught, with server totals on top. Counts offline players too.
- Optional thread that announces every new #1 ("👑 X took #1 in Richest from Y").
- Players need 30 minutes of playtime to be ranked; staff can be hidden. Categories can be turned off.
- Admin: `/leaderboard status|refresh|repost|reload|webhook <url>`; settings in `leaderboard.yml`.

## Paper 1.11.0
- **Market Board** (new): the shop's Discord channel, replacing the shop-updates and shop-transactions channels.
  - A board message that keeps itself up to date: today's trades and totals, most bought and sold items, top traders, and prices dynamic pricing has pushed down or up.
  - **New in the Shop** posts by themselves when items are added, removed or repriced (on start and whenever the shop reloads, in-game editor included). `/market note <text>` puts your own words on top of the next one.
  - `/market announce <text>` posts a Shop Announcement.
  - Trade feed in a thread: every trade with the player's name, gathered into one message a minute, repeat trades of the same item merged.
- Admin: `/market status|refresh|repost|reload|webhook <url>`; settings in `market-board.yml`.

## Paper 1.10.0
- **Kingdom Board** (new): one Discord channel with a **Factions** message and a **Clans** message that update themselves in place, replacing the daily faction and clan posts. Factions show members (online ones in bold); clans show leaders, members, kills, deaths, KDR, bank, allies, rivals and founding date, biggest clan first.
- Optional event feed in one shared thread, or separate Faction Changes and Clan Changes threads: faction joins and switches, new and disbanded clans, members joining and leaving, new leaders, alliances and rivalries.
- Admin: `/kingdomboard status|refresh|repost|reload|webhook <url>`; settings in `kingdom-board.yml`.

## Paper 1.9.1
- **Classes**: Vampire and Miner Night Vision no longer flickers. It stays steady while it applies and switches off cleanly at dawn (Vampire) or above Y 50 (Miner). Night Vision potions are left alone.

## Paper 1.9.0
- **Compass Menu on Java**: Java players can now right-click a compass too, and get a chest menu with the same buttons as the Bedrock form (each button has a Java `item:` icon in `config.yml`). Players who can use WorldEdit's compass wand (operators) sneak + right-click for the menu, so the wand still works. Lodestone linking is unaffected.

## Paper 1.8.0
- **Classes are open to everyone**: `/class` opens the class menu for all players (Bedrock players get a native form). After picking, you wait **5 minutes** before changing again (your first pick is free; operators don't wait). `/setclass` stays operator-only.
- **Bedrock Menu**: new **Pick a Class** button.
- **Rebalanced classes** so none is too strong, especially in PvP:
  - On-hit abilities (Pyro, Paladin, Plaguebearer, Necromancer, Vampire) only work on fully charged, direct hits, not spam-clicks or sweeps.
  - Warrior: Strength I only (lost Haste). Acrobat: Speed I (was II). Ghoul: Strength I at night (was II), no more night Regeneration.
  - Paladin: lost permanent Resistance; undead now hit them 25% softer. Sentinel: Resistance II while sneaking (was III), thorns 1 damage (was 2).
  - Miner: Haste I, Haste II only below Y 50. Tank: Resistance I (was II) plus half knockback.
  - Plaguebearer: Poison I for 3s (was Poison II for 4s). Necromancer: Wither 3s (was 4s), Absorption 15s (was 30s). Pyro: fire 3s (was 4s).
  - Bard: Regeneration goes to nearby players only, not the bard. Druid: regenerates only after 5 seconds without being hurt. Vampire: lost Strength at night.

## Paper 1.7.2
- **Bedrock Menu**: new **Hotbar Refill On/Off** (`/refill`) and **Best Tools On/Off** (`/bt`) buttons.

## Paper 1.7.1
- Chest sorting (Chestsort+) no longer scrambles plugin menus (server menus, shops, the Bedrock Menu and other GUIs) when they open. Real chests, barrels, shulker boxes, ender chests, minecarts and pack animals still sort.

## Paper 1.7.0
- **Bedrock Menu**: Bedrock players right-click a compass to open a Bedrock menu with a button for each handy command (What's New, Spawn, Home, Balance, PvP, Unload, Dump, Chest Sorting, Lumberjack, Slots). The buttons, their pictures and the title are set in `config.yml` (`bedrock_menu`). Needs Floodgate; Java players and lodestone linking are unaffected.

## Paper 1.6.0
- **Lumberjack**: chop a tree with an axe and the whole tree comes down. Each log is broken as if you broke it (claims and regions respected, normal drops, the axe wears per log and stops one hit before breaking). Sneak to chop one log; `/lumberjack` (or `/lj`) turns it on or off for you. Only natural trees: logs players placed are never chained, so log builds are safe.

## Paper 1.5.3
- The Prank Button is called the **Odd Button** everywhere players see it (item name, chat prefix, setup menu), so pushing one stays a surprise.

## Paper 1.5.2
- Prank Button chat messages start with "Odd Button:".

## Paper 1.5.1
- Prank Buttons are protected: only admins can break one or the block it hangs on, and explosions, pistons, water and lava can't remove one.
- No prank farming: killer chickens drop no loot, XP or eggs and can't be bred; anvils and cobwebs from pranks drop nothing; anvil-shower anvils vanish after 15 seconds (was 30).

## Paper 1.5.0
- A block placed where WorldGuard or GriefPrevention don't allow building is given back instead of vanishing (worst for Bedrock players).

## Paper 1.4.0
- **Area Titles**: `/areatitle create <name> <radius>` makes an area; players see its title when they walk in (once per visit, with a cooldown, default 5 minutes). Saved in `areas.yml`.
- Music Selector: the Tears and Lava Chicken discs.

## Paper 1.3.0
- `/unload` puts your items into nearby chests that already hold the same item; `/dump` empties your inventory into nearby chests. Hotbar, armor and offhand stay put, only chests you could open are used (claims and regions respected), within 10 blocks.

## 0.8.1
- Works with Fabric Loader 0.19 too (it needed 0.20.1).

## 0.8.0
- Now for Minecraft 26.2 (Fabric). No longer works on 1.21.1.
- Settings saved by the 1.21.1 version (zones, crates, classes, music, rewards, mob money) don't carry over.

## Paper 1.2.1
- `/cleanup` also clears mobs named by plugins (like Skeleton Variants); only name-tagged mobs are kept.

## Paper 1.2.0
- **World Cleanup**: `/cleanup` clears hostile mobs, arrows, XP orbs and dropped items in every world. Name-tagged mobs and Citizens NPCs are left alone.

## Paper 1.1.0
- Activity Rewards (Money through Vault, AFK through Essentials), Loot Crates, the Music Selector and the Prank Button.

## Paper 1.0.0
- First Paper plugin version, starting with Classes (`/class`, `/setclass`).

## 0.7.0
- The Prank Button.

## 0.6.0
- The Music Selector.

## 0.5.0
- Classes.

## 0.4.0
- Adventure Zones.

## 0.3.0
- Loot crates (Crate, Spooky Crate, Holiday Crate) and `/crates`.

## 0.2.0
- Mob Money, and Activity Rewards with AFK detection.

## 0.1.0
- First Java (Fabric 1.21.1) version of Coberto's Utilities: creeper anti-grief and gamemode shortcuts.
