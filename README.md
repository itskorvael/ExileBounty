# ExileBounty

Player bounties for a Paper server, with a second way to collect: exile the target into the Nether. Exile is gated by entry and exit portals you build.

Needs Paper 26.1.2 or 26.2 and Java 25. It doesn't need ExilePearl or Towny. With [GeoEconomy](https://github.com/itskorvael/GeoEconomy) installed, every bounty is in a currency the funder picks. Without it, bounties are paid through Vault (one currency) or in an item.

## How it works

```
 place bounty ──► hunter kills target ──► paid            (kill / either)
                          │
                          └─ with a Writ of Exile ──► target EXILED to the Nether ──► paid
                                                           │
   entry portal (overworld) ◄── delivers ─────────────────┘
                                                           │
   exit portal (Nether) ◄── the only way back ─────────────┘
```

Exile is a flag that survives logging out, dying and restarts. While it's set:

- every respawn lands in the Nether (beds and anchors are ignored)
- teleporting to another world is cancelled, whether it comes from another plugin, `/tp` or an ender pearl
- the commands in `exile.blocked-commands` (`/home`, `/spawn`, `/tpa` and so on) are cancelled
- ordinary nether portals do nothing, so a hand-lit portal can't be used to escape
- the only way out is a registered exit portal

Entry portals are one-way, overworld to Nether, and open to everybody. Walking into one doesn't exile you. Exit portals are one-way, Nether to overworld. They're the only way out for an exile (after their minimum sentence and an optional toll), and by default an ordinary way out for everyone else. A freed exile gets a short bounty-immunity window so they can't be re-captured the moment they step out.

Every portal has a landing portal at the other end, and you choose where it is. You arrive in front of the landing. It's inert: it never sends anyone anywhere, so entry portals can't be walked back through and exit portals can't be walked into from the other side.

Bounties are suspended while their target is exiled, and the expiry clock stops.

## Bounty modes

| Mode | Paid when |
|---|---|
| `kill` | another player kills the target |
| `capture` | a hunter carrying a Writ of Exile kills the target, which exiles them |
| `either` | the target is killed. A kill with a writ in the inventory also exiles |

Whoever first funds a bounty on a target picks the mode, and later funders add to the same pool.

A writ is crafted. By default it's a ring of 6 paper around an ender pearl with obsidian underneath (`PPP / PEP / POP`). The recipe shows up in the recipe book on join and can be changed under `writ.recipe` in `config.yml` (any 1-3 row grid, any ingredients, or off). A finished writ can't be used to craft another, and `exilebounty.writ.craft` controls who can craft one. A writ is used up when it exiles someone.

### Sentences

Someone exiled with a writ serves a minimum sentence (`writ.min-sentence-minutes`, 60 by default). No exit portal lets them out before it's over, whatever the toll. Only time spent online counts, so logging off doesn't shorten it. If `exile.min-sentence-minutes` is longer, that one applies. Staff exiles made with `/exile` only use the `exile` setting.

Whoever places a `capture` or `either` bounty can choose how long a captured target serves: `/bounty place Bob 500 gold capture sentence 3h`, or the clock in the bounty menu (click to step through lengths, right-click to type one like `90m` or `1h30m`). It can't be shorter than `writ.min-sentence-minutes` or longer than `bounty.max-sentence-hours` (6 by default). Only the first funder sets it. When a writ exiles someone, the longest of the bounties' sentences, the writ minimum and `exile.min-sentence-minutes` is the one served. The sentence shows in `/bounty check` and on the bounty's page in the menu.

### Fees

The placement fee (`bounty.placement-fee-percent`, 7% by default) is higher for a bounty that can exile someone. `capture` and `either` add `bounty.capture-extra-fee-percent` (5), and every hour of sentence above the shortest adds `bounty.sentence-extra-fee-percent-per-hour` (2). The anonymous surcharge goes on top if you use it. Adding to an existing bounty costs what that bounty costs, whoever started it. The menu buttons show the fee they charge, and nothing is charged for a sentence that's refused.

### Anonymous bounties

Add `anonymous` to `/bounty place` (or use the Anonymous switch in the menu) to keep your name out of the funder list and announcements. It costs an extra 10% (`bounty.anonymous` in `config.yml`). Staff can still see who's behind a bounty with `/bounty funders <id>`.

## One bounty per currency

With GeoEconomy, `/bounty place <player> <amount> <currency> [mode]` puts the bounty in that currency, for example `/bounty place Bob 50 gold` or `/bounty place Bob 30 silver capture`.

- A target can have one bounty per currency. Funders in the same currency pool together. A funder in another currency makes a separate bounty with its own pool and mode.
- If you leave the currency out, it uses `bounty.default-currency` if set, otherwise the one currency you hold, otherwise it asks which. The third word can also be the mode (`/bounty place Bob 50 kill`).
- A kill is checked against every bounty on the target at once. `kill` and `either` bounties pay on any kill, each in its own currency. `capture` bounties pay only if a writ exiled the target. If the killer funded one of them, that one is refused (and they're told why) but the others still pay.
- If staff delete a currency with `/eco delete`, its bounties are closed and their funders told. The money held for them went with the currency, so there's nothing to pay or refund. Bounties in other currencies are untouched.
- An open bounty's pool sits in an escrow account inside GeoEconomy, so nothing is created or destroyed while it's open. The placement fee and the cancel penalty go into that currency's bank (the issuer's treasury) instead of being destroyed. Payouts and refunds come out of the escrow in the bounty's currency, even for offline players.
- Exit-portal tolls are charged in `gates.exit.toll-currency` and also go to that currency's bank.

## Anti-abuse

Every claim is refused when:

- the hunter is the target, or funded the bounty
- the hunter connects from the same address as the target, or as someone who funded the bounty (`block-funder-ip-claims`)
- the pair is on cooldown, or the hunter has already been paid 3 times on the same target within a week (`max-claims-per-pair`)
- the target hasn't played long enough
- the target is exiled or was recently released, or the hunter is exiled
- the target collected a bounty on the hunter in the last 24 hours, which looks like two players trading kills (`block-traded-kills`)
- the hunter has already been paid 6 times in the last hour (`max-claims-per-hour`)

Funds are escrowed when a bounty is placed, and unclaimed bounties refund after `bounty.expiry-days`. Every payout and refusal goes in a claim log that staff read with `/bounty log [player] [page]`. Online staff are told when a claim is refused for an abuse reason (`rules.notify-staff`). Everything is also written to an `audit` table in the database. Addresses are stored only as salted hashes.

## The bounty menu

`/bounties` (alias `/bountymenu`) opens a menu so nobody has to remember the commands.

- Active bounties: everyone with a price on their head, shown as their own head. The lore lists, per currency, the pool, the mode, the number of funders, the time left and what you've put in. Most wanted first, 45 per page.
- A player's page (click a head): one item per currency with the mode, top funders and expiry. Click one to add to it.
- Place a bounty: pick a player (heads of who's online), then a currency you hold, then an amount. The amount buttons spend 10, 25 or 50% of what you hold (`menu.amount-percents`) or everything, fee included, and show exactly what you'd pay. The name tag closes the screen so you can type an exact amount in chat (`cancel`, or 30 seconds without an answer, brings you back). A new bounty's mode can be cycled before you place it. An existing one keeps its mode.
- My bounties: the ones you funded. Click one to cancel your share. It shows what you get back and the penalty first.

`/bounties active` and `/bounties mine` skip the hub. The menus are read-only. Texts are in `messages.yml` under `menu:`. Viewing needs `exilebounty.bounty.view`. Placing and cancelling need `exilebounty.bounty.place`, same as the commands.

## Commands

| Command | Permission (default) |
|---|---|
| `/bounty place <player> <amount> [currency] [kill\|capture\|either] [sentence <time>] [anonymous]` | `exilebounty.bounty.place` (all) |
| `/bounty list [page]`, `/bounty check <player>` | `exilebounty.bounty.view` (all) |
| `/bounties [active\|mine]` | `exilebounty.bounty.view` (all) |
| `/bounty cancel <id>` (a penalty is kept) | `exilebounty.bounty.place` |
| `/bounty claim` (money that arrived while you were offline) | `exilebounty.bounty.view` |
| `/bounty writ give <player> [n]`, `/bounty void <id>`, `/bounty funders <id>`, `/bounty log` | `exilebounty.bounty.admin` (op) |
| `/exile add <player> [reason]`, `release <player>`, `list`, `status [player]` | `exilebounty.exile` (op) |
| `/exile arrival set` (stand in the Nether), `/exile reload`, `/exile backup` | `exilebounty.exile` |
| `/exilegate create <job> <name>` | `exilebounty.gate` (op) |
| `/exilegate landing <name>`, `register <job> <name>`, `role <gate> <job> [name]` | `exilebounty.gate` |
| `/exilegate link <a> <b>`, `unlink <name>`, `setspawn <name>` | `exilebounty.gate` |
| `/exilegate remove <name>`, `list`, `info <name>`, `tp <name>` | `exilebounty.gate` |

`/gate` is an alias for `/exilegate`. `exilebounty.bypass` (op) lets staff ignore the exile restrictions and edit portal structures, and `exilebounty.admin` grants everything above.

## Setting up portals

`/exilegate create` builds a 3x3 portal in an obsidian frame four blocks in front of you. Entry portals are crowned with soul lanterns and exit portals with plain lanterns. `landing` builds the matching portal where you stand, and that's the one people arrive beside.

An entry portal (overworld to Nether):

```
/exilegate create entry Gate       # in the overworld: the portal people step into
# now go to the Nether and stand where people should arrive:
/exilegate landing Gate            # builds "Gate-landing" here and pairs it
```

An exit portal (Nether to overworld), as many as you like:

```
/exilegate create exit Freedom     # in the Nether: the portal people step into
# now go to the overworld and stand where people should come out:
/exilegate landing Freedom
```

Each side of a pair goes wherever you like, so a portal can drop you far from where you stepped in. To nudge an arrival point without rebuilding, stand there and run `/exilegate setspawn Gate-landing`. An exile can leave through any exit portal, so scatter or hide them to control how hard escape is.

Where a portal stands decides its role: an entry portal inside the exile world, or an exit portal outside it, is an arrival-only landing. `/exilegate list` shows each portal's role. A source portal with no landing sends people to the global arrival point (`/exile arrival set`) if it's an entry, or to the main world's spawn if it's an exit.

`create` and `landing` clear a 7x5x5 volume around the portal, so run them somewhere you don't mind losing blocks. The portals are protected from breaking, placing, fluids, fire and explosions.

### One portal, two jobs

A portal can do two jobs at once. The usual case is one overworld portal that is both the entry people step into and the place the exit from the Nether lands, and one Nether portal that is both the exit people step into and where the entry lands. Each job is registered as its own gate on the same portal, so each has its own partner:

```
/exilegate register entry Hub                    # looking at a lit portal in the overworld
/exilegate role Hub exit-landing                 # the same portal is also where the exit lands
# in the Nether, at a lit portal there:
/exilegate register exit Pit
/exilegate role Pit entry-landing
/exilegate link Hub Pit-entry-landing            # step into Hub, arrive beside Pit
/exilegate link Pit Hub-exit-landing             # step into Pit, arrive beside Hub
```

`register` and `create` take the same four jobs (`entry`, `exit`, `entry-landing`, `exit-landing`) and tell you if the portal is on the wrong side of the exile world. Entries and exit landings stand outside it, exits and entry landings inside. `/exilegate list` shows both jobs of a double portal, and `/exilegate info` names the other jobs on its sheet. When someone steps into a portal that does both, the job people step into wins over the one they arrive beside. `/exilegate remove <name>` removes one job and the other keeps working.

## Configuration

`config.yml` (economy, bounty limits, anti-abuse rules, writ, exile, gates) and `messages.yml` (every message, in MiniMessage format) are created on first run. `/exile reload` re-reads both.

`economy.provider` (default `GEOECONOMY`):

- `GEOECONOMY`: bounties are in GeoEconomy currencies, one per bounty. Bounties are off until GeoEconomy is installed.
- `VAULT`: one currency through Vault (with GeoEconomy, the one in its `vault.currency` setting). Fees are destroyed.
- `ITEM`: pay in `economy.item` (diamonds by default). No economy plugin needed. One currency, fees destroyed.
- `AUTO`: GeoEconomy if installed, else Vault, else items. Avoid it on a live server, because an economy plugin that loads late could change which one is used.

Other settings worth knowing: `bounty.default-currency`, `bounty.announce-threshold` (single-currency economies), `bounty.announce-supply-percent` (GeoEconomy: announces bounties worth that share of a currency's supply, since a flat number means different things in different currencies) and `gates.exit.toll-currency`.

Money that can't be delivered right away (only possible with an item economy and an offline player) is held as a credit per currency and delivered when they join, or with `/bounty claim`.

Data lives in `plugins/ExileBounty/exilebounty.db` (SQLite), which is copied into `plugins/ExileBounty/backups` at start and every 6 hours (see `backups` in `config.yml`). `/exile backup` makes one now. Paper downloads the SQLite driver on first start, so the server needs internet access once.

## Building

```bash
./gradlew build                                   # Paper 26.1.2: build/libs/ExileBounty-1.0.0.jar
./gradlew build -PpaperApi=26.2.build.135-stable -PapiVersion=26.2
                                                  # Paper 26.2: build/libs/ExileBounty-1.0.0-paper-26.2.jar
```

It's the same code for both; only `api-version` in `paper-plugin.yml` differs.

## Testing

There are 31 unit tests (claim rules, portal geometry and roles, linking, storage including upgrading older databases, time formatting). I've also run it on real Paper 26.1.2 and 26.2 servers with simulated players, the real Vault jar and GeoEconomy, including a restart. That covered placing, pooling, cancelling and expiring bounties in several currencies, kills against several bounties at once, writs and exile, and the escrow surviving a restart.

Not tried with a real client connected: crafting a writ, the look of walking into a portal, and respawn routing for an exiled player. Deaths in the tests were simulated by firing the death event.

## Licence

All rights reserved. ExileBounty is free to use: you can download it and run it on your own server, including one that takes donations. You can't redistribute it, publish modified versions or sell it. See [LICENSE](LICENSE) for the full terms.
