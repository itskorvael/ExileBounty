# ExileBounty

Player bounties for a geopolitical Paper server, with **exile into the Nether** as a
second way to collect — and the **entry and exit portals** that gate it.

Built for **Paper 26.1.2** and **Paper 26.2** (Java 25). Standalone: no ExilePearl or Towny
required. With **GeoEconomy** installed, **every bounty is in a currency its funder chooses**; without it,
bounties are paid through Vault (one currency) or in an item.

## How it works

```
 place bounty ──► hunter kills target ──► paid            (KILL / EITHER)
                          │
                          └─ with a Writ of Exile ──► target EXILED to the Nether ──► paid
                                                           │
   entry gate (overworld) ◄── delivers ───────────────────┘
                                                           │
   exit gate (Nether) ◄── the ONLY way back ───────────────┘
```

* **Exile** is a persistent flag. It survives logout, death and restarts. While it is set:
  * every respawn lands in the Nether (beds and anchors are ignored);
  * teleporting to another world is cancelled (other plugins, `/tp`, ender pearls);
  * escape commands in `exile.blocked-commands` (`/home`, `/spawn`, `/tpa` …) are cancelled;
  * **ordinary nether portals do nothing** — a hand-lit portal can't be used to escape;
  * the only portal that frees them is a registered **exit gate**.
* **Entry portals** are one-way, **overworld -> Nether**, open to everybody. They do not exile you.
* **Exit portals** are one-way, **Nether -> overworld**: the only way out for an exile (after their
  minimum sentence, and the optional toll), and by default an ordinary way out for everyone else.
  Freed exiles get a short bounty-immunity window so they can't be re-captured the moment they step out.
* **Every portal has a landing portal at the other end, and you choose where it is.** The landing is
  where you arrive: you spawn right in front of it. It is inert - it never sends anyone anywhere, so
  entry portals can't be walked back through and exit portals can't be walked into from the other side.
* Bounties are **suspended** while the target is exiled (and the expiry clock stops).

### Bounty modes

| Mode | Paid when |
|---|---|
| `kill` | the target is killed by another player |
| `capture` | the target is killed by a hunter carrying a **Writ of Exile**, which exiles them |
| `either` | the target is killed; a kill with a writ in the inventory also exiles |

The mode is chosen by whoever first funds a bounty on that target; later funders add to the
same pool. A writ is **crafted**: by default a ring of 6 paper around an ender pearl, with obsidian underneath
(`PPP / PEP / POP`). The recipe appears in the recipe book on join and is configurable under
`writ.recipe` in `config.yml` (any 1-3 row grid, any ingredients, or switch it off). A finished writ
can't be used as an ingredient for another, and `exilebounty.writ.craft` controls who may craft one.
A writ is consumed when it exiles someone. Someone exiled with a writ serves a **minimum sentence** (`writ.min-sentence-minutes`, 60 by default): no exit
gate lets them out before it is over, whatever the toll. **Only time spent online counts**: the clock stands still while they are logged off,
so logging out does not shorten it. If `exile.min-sentence-minutes` is longer, that one applies; staff exiles with `/exile` only use the
`exile` setting.

**Choosing the sentence.** Whoever places a `capture` or `either` bounty can choose how long a captured target must serve:
`/bounty place Bob 500 gold capture sentence 3h`, or the clock in the bounty menu (click to step through the lengths, right-click to type
one such as `90m` or `1h30m`). It can't be shorter than `writ.min-sentence-minutes` or longer than `bounty.max-sentence-hours`
(6 by default), and without one the minimum applies. Only the first funder of a bounty sets it. When a writ exiles someone the
longest sentence among the bounties it pays, the writ minimum and `exile.min-sentence-minutes` is the one served. The sentence shows in
`/bounty check` and on the bounty's page in the menu.

**Fees.** The placement fee (`bounty.placement-fee-percent`, 7% by default) is higher for a bounty that can exile someone: `capture` and
`either` add `bounty.capture-extra-fee-percent` (5), and every hour of sentence above the shortest adds
`bounty.sentence-extra-fee-percent-per-hour` (2) more, on top of the anonymous surcharge if you use it. Adding to a bounty that already
exists costs what that bounty costs, whoever started it. The buttons in the menu show the fee they charge, so it changes as you change the
mode or the sentence. Nothing is charged for a sentence that is refused.

### Anti-abuse (every claim)

No self-claims · no claims by anyone who funded the bounty · no claims from the same IP as the
target · per-pair cooldown · minimum target playtime · exiles can't collect bounties · targets
that are exiled or recently released can't be claimed. Funds are escrowed when a bounty is
placed; a placement fee is charged; unclaimed bounties refund after `bounty.expiry-days`.
Everything is written to an `audit` table in the database.

### A currency per bounty

With GeoEconomy, `/bounty place <player> <amount> <currency> [mode]` puts the bounty in that currency
(`/bounty place Bob 50 gold`, `/bounty place Bob 30 silver capture`).

* A target can have **one bounty per currency**. Funders in the same currency pool together; a funder in another
  currency makes a separate bounty, each with its own pool and mode.
* **Leave the currency out** and it uses `bounty.default-currency` if you set one, else the one currency you hold if it's
  just one; otherwise it asks which. The third word may also be the mode (`/bounty place Bob 50 kill`).
* A **kill is judged against every bounty on the target** at once. KILL and EITHER bounties pay on any kill, each in its
  own currency; CAPTURE bounties pay only if a writ exiled the target. If the killer funded one of them, that one is
  refused (and they are told why) but the others still pay.
* **If staff remove a currency** (`/eco delete`), bounties in it are closed - the money held for them went with the currency, so there is nothing to pay or refund - and their funders are told. Bounties in other currencies are untouched.
* **Where the money sits:** an open bounty's pool is held in an escrow account *inside GeoEconomy*, so nothing is created or
  destroyed while it is open. The placement fee and the cancel penalty go into **the bounty currency's bank**, the
  issuer's treasury, instead of being destroyed. Payouts and refunds come out of the escrow, in the bounty's currency,
  even to players who are offline.
* Exit-portal tolls are charged in `gates.exit.toll-currency` and also go to that currency's bank.

## The bounty menu

`/bounties` (alias `/bountymenu`) opens a menu, so nobody has to remember the commands:

- **Active bounties** — everyone with a price on their head, each shown as **their own head** (their skin). The head's
  lore has one line per currency: the pool, the mode, how many funders and the time left, and what you put in yourself.
  Most-wanted first, 45 per page.
- **A player's page** (click a head) — one item per currency with the mode, top funders and expiry. Click one to add to it.
- **Place a bounty** — pick a player (heads of who is online), then a currency you hold, then an amount. The amount
  buttons spend 10/25/50% of what you hold (`menu.amount-percents`) or everything, fee included, and show exactly what
  you pay. **Type an amount** (the name tag) closes the screen so you can type exactly how much the bounty should be in
  chat, from the minimum to the maximum with the fee added on top (`cancel` or 30 seconds without an answer brings you back).
  A new bounty's mode can be cycled before you place it; an existing one keeps its mode.
- **My bounties** — the bounties you funded. Click one to cancel your share; it shows what you get back and the penalty first.

`/bounties active` and `/bounties mine` skip the hub. Menus are read-only (clicks, shift-clicks and drags are cancelled).
Every text and tooltip is in `messages.yml` under `menu:`. Needs `exilebounty.bounty.view`; placing and cancelling from
the menu need `exilebounty.bounty.place`, same as the commands.

## Commands

| Command | Permission (default) |
|---|---|
| `/bounty place <player> <amount> [currency] [kill\|capture\|either] [sentence <time>] [anonymous]` (time like `3h`, `90m`, `1h30m`) | `exilebounty.bounty.place` (all) |
| `/bounty list [page]`, `/bounty check <player>` | `exilebounty.bounty.view` (all) |
| `/bounties [active\|mine]` — the bounty menu with player heads | `exilebounty.bounty.view` (all) |
| `/bounty cancel <id>` — withdraw your contribution (a penalty is kept) | `exilebounty.bounty.place` |
| `/bounty claim` — collect money that arrived while offline | `exilebounty.bounty.view` |
| `/bounty writ give <player> [n]` (hand out writs), `/bounty void <id>` | `exilebounty.bounty.admin` (op) |
| `/exile add <player> [reason]`, `release <player>`, `list`, `status [player]` | `exilebounty.exile` (op) |
| `/exile arrival set` (stand in the Nether), `/exile reload` | `exilebounty.exile` |
| `/exilegate create <job> <name>` — build a portal in front of you (`job` is `entry`, `exit`, `entry-landing` or `exit-landing`) | `exilebounty.gate` (op) |
| `/exilegate landing <name>` — build the portal people **arrive** at, where you stand, and pair it | `exilebounty.gate` |
| `/exilegate register <job> <name>` — adopt the lit portal you're looking at, as any of the four jobs | `exilebounty.gate` |
| `/exilegate role <gate> <job> [name]` — give a portal that is already registered a second job | `exilebounty.gate` |
| `/exilegate link <a> <b>` / `unlink <name>` — pair / unpair a portal with a landing you already have | `exilebounty.gate` |
| `/exilegate setspawn <name>` — move where people arriving at that portal appear | `exilebounty.gate` |
| `/exilegate remove <name>`, `list`, `info <name>`, `tp <name>` | `exilebounty.gate` |

`/gate` is an alias for `/exilegate`. `exilebounty.bypass` (op) lets staff ignore the exile
restrictions and edit gate structures; `exilebounty.admin` grants all of the above.

## Setting up the portals

`create` builds a 3x3 portal in an obsidian frame four blocks in front of you. Entry portals are
crowned with **soul lanterns**, exit portals with plain **lanterns**. `landing` builds the matching
portal where you stand - that is the one you arrive beside.

**An entry portal** (overworld -> Nether):

```
/exilegate create entry Gate       # in the overworld: the portal people step into
# now go to the Nether and stand where people should arrive:
/exilegate landing Gate            # builds "Gate-landing" here and pairs it; arrivals spawn at your feet
```

**An exit portal** (Nether -> overworld), as many as you like:

```
/exilegate create exit Freedom     # in the Nether: the portal people step into
# now go to the overworld and stand where people should come out (a hidden spot, a village...):
/exilegate landing Freedom
```

Each side of a pair is placed wherever you like, so a portal can drop you far from where you
stepped in. To nudge an arrival point without rebuilding anything, stand there and run
`/exilegate setspawn Gate-landing`. An exile can leave through *any* exit portal, so scatter them
(or hide them) to control how hard escape is.

Where a portal stands decides its role: an entry portal in the exile world, or an exit portal
outside it, is an arrival-only landing. `/exilegate list` shows each portal's role. A source
portal with no landing sends people to the global arrival point (`/exile arrival set`) if it is an
entry, or to the main world's spawn if it is an exit.

### One portal, two jobs

A portal can do two jobs at once. The usual case: one portal in the overworld is the **entry** people step into
*and* the place the **exit** from the Nether lands; one portal in the Nether is the **exit** people step into *and* where
the entry lands. Each job is registered as its own gate on the same portal sheet, so each has its own partner:

```
/exilegate register entry Hub                    # looking at a lit portal in the overworld: this is now an entry
/exilegate role Hub exit-landing                 # the same portal is also where the exit lands ("Hub-exit-landing")
# in the Nether, at a lit portal there:
/exilegate register exit Pit
/exilegate role Pit entry-landing                # ("Pit-entry-landing")
/exilegate link Hub Pit-entry-landing            # step into Hub -> arrive beside Pit
/exilegate link Pit Hub-exit-landing             # step into Pit -> arrive beside Hub
```

`/exilegate register` and `create` take the same four jobs, and say so if the portal is on the wrong side of the exile world
(entries and exit landings stand outside it, exits and entry landings inside). A portal that does two jobs shows both in
`/exilegate list`, and `/exilegate info` names the other jobs on its sheet. Where someone steps into a portal that is both,
the job people step into wins over the one they arrive beside. Remove a job with `/exilegate remove <name>`; the portal's
other job keeps working. Arrivals at a job's landing appear at its `setspawn` point (the front of the portal by default for
`role`).

`create` and `landing` clear a 7x5x5 volume around the portal - run them somewhere you don't mind
losing blocks. The portals are protected from breaking, placing, fluids, fire and explosions.

## Building

```bash
./gradlew build                                   # Paper 26.1.2  -> build/libs/ExileBounty-1.0.0.jar
./gradlew build -PpaperApi=26.2.build.135-stable -PapiVersion=26.2
                                                  # Paper 26.2    -> build/libs/ExileBounty-1.0.0-paper-26.2.jar
```

Prebuilt copies of both jars are in `dist/`. The jar is the same code for both lines; only
`api-version` in `paper-plugin.yml` differs. The SQLite driver is downloaded by Paper's library
loader on first start, so the server needs internet access once.

## Configuration

`config.yml` (economy, bounty limits, anti-abuse rules, writ, exile, gates) and `messages.yml`
(every message, MiniMessage format) are created on first run. `/exile reload` re-reads both.

* `economy.provider` (default `GEOECONOMY`):
  * `GEOECONOMY` - bounties are in GeoEconomy currencies, one per bounty (see above). Bounties are disabled until
    GeoEconomy is installed.
  * `VAULT` - classic Vault: **one** currency (with GeoEconomy, the one in its `vault.currency` setting). Fees are destroyed.
  * `ITEM` - pay in `economy.item` (default diamonds); no economy plugin needed. One currency; fees are destroyed.
  * `AUTO` - GeoEconomy if installed, else Vault, else items (avoid it on a live server: a late-loading economy plugin
    could change which one is used).
* `bounty.default-currency`, `bounty.announce-threshold` (single-currency economies) and
  `bounty.announce-supply-percent` (GeoEconomy: announce bounties worth that percentage of the currency's supply, since
  a flat number means different things in different currencies), `gates.exit.toll-currency`.
* Money that could not be delivered right away (only possible with an item economy and an offline player) is held as a
  credit per currency and delivered when they join (or with `/bounty claim`).
* Data lives in `plugins/ExileBounty/exilebounty.db` (SQLite).

## Status

Compiles cleanly against both API lines and passes 31 unit tests (claim rules, gate geometry and roles, gate linking,
storage including the upgrade of databases from before bounties had currencies, time formatting).

Booted on real **Paper 26.1.2 (build 74)** and **Paper 26.2 (build 135)** servers with simulated players, the **real
Vault 1.7.3 jar** and GeoEconomy, including a restart. Everything below passed on both:

* **Per-bounty currencies:** placing in a chosen currency (and the fee going to that currency's bank); pooling in one
  currency and separate bounties in another; defaults and every refusal (unknown currency, unknown mode, too small, can't
  afford); the held money always equalling the open bounties; cancelling (75% back, the penalty to the bank); expiry and
  staff voids refunding in the right currency; the VAULT single-currency mode and switching back; tolls.
* **Real kill events** against several bounties at once: no writ (EITHER pays, CAPTURE doesn't and the hunter is told why),
  a writ (the target is exiled, the CAPTURE bounty pays, the writ is used up), a funder killing the target (refused for the
  bounty she funded, paid for the one she didn't), and the pair cooldown.
* **A restart:** the open bounties, the escrow and the cooldown all survive, and a new hunter then collects both bounties,
  each in its own currency, leaving the escrow empty.
* Gates, portals, exile, the crafting recipe, and persistence, as before.

**Not exercised with a real player connected** (needs a Minecraft client): actually crafting a writ, the visual
experience of walking into a portal and the portal-wait animation, and respawn routing for an exiled player. Deaths were
simulated by firing the death event, not by a player being killed.

## Anonymous bounties

`/bounty place <player> <amount> [currency] [mode] anonymous` (or the **Anonymous** switch in the bounty menu) keeps your name out of
the funder list on the target's page and out of announcements. It costs an extra 10% fee (`bounty.anonymous` in `config.yml`). Staff can
still see who is behind a bounty with `/bounty funders <id>`.

## Anti-abuse rules

Besides the playtime, same-connection, contributor and pair-cooldown rules, a claim is refused when:

* the hunter has already been paid 3 times on the same target within a week (`max-claims-per-pair`),
* the hunter connects from the same address as someone who funded the bounty (`block-funder-ip-claims`),
* the target collected a bounty on the hunter in the last 24 hours, which looks like two players trading kills (`block-traded-kills`),
* the hunter has already been paid 6 times in the last hour (`max-claims-per-hour`).

Every payout and refusal is written to a claim log; staff read it with `/bounty log [player] [page]`, and staff who are online are told when a
claim is refused for one of the abuse reasons (`rules.notify-staff`). Addresses are stored only as salted hashes.

## Backups

The database is copied into `plugins/ExileBounty/backups` at start and every 6 hours (`backups` in `config.yml`); `/exile backup` makes one now.
