# ReportDesk Platform Description (Modrinth / Hangar)

> Paste the **Long Description** into the project description field; use the **Short Summary** for the summary field; use the **One-Liner** for the tagline field (if the platform has one).
> Source & docs: <https://github.com/WilliamNexus/ReportDesk> · License: GPL-3.0-only

---

## One-Liner (Tagline)

Verdicts, not log lines. One-jar desk: in-game filing, in-browser verdicts, crash-proof audit. Install, restart, live.

---

## Short Summary

A single-jar Minecraft reporting desk: in-game GUI, browser console, full audit trail. Install, restart, and you're live.

---

## Long Description

# ReportDesk — Every Report Gets a Verdict You Can Defend

**In one line: ReportDesk is a complete reporting desk for your server — players file in-game, staff handle it from their browser, and every case leaves a traceable record — all in a single jar, no database to install.**

*Built for anyone running a community or survival server who's ever had to read reports by hand.*

Most reporting plugins forward the message and stop there. ReportDesk keeps going: who reported, who was reported, on what basis it was judged, and what the trail shows if the verdict changed.

Players file with a single `/report`. Staff triage, reply, and adjudicate in-game or from a browser console. Every case carries its own status, priority, and verdict, and nothing is lost when the server restarts.

## Core workflow

- **Every case has a beginning and an end.** From `OPEN` all the way to `RESOLVED`, `REJECTED`, `DUPLICATE`, or `AUTO-CLOSED` — with claim, transfer, two-way replies, and CSV export along the way. Cases can be reopened when new evidence arrives, and reporters can always see where their report stands.

- **Your server won't notice it's running.** The core flow adds almost nothing to your tick time. Heavy work like saving and exporting happens in the background, and the optional extras (evidence capture, movement sampling, auto-detection) are off by default — off means they simply don't run.

- **A crash won't cost you a case.** Changes are written one line at a time and packed into snapshots regularly; if the server dies mid-write, the next boot picks up where it left off. Staff actions are logged to daily audit files you can keep or purge on a schedule.

- **Your admin panel lives in a browser tab.** No second server to deploy: the console ships inside the jar and updates in real time as cases move. One screen for the queue, replies, evidence, trends, SLA, player history, and config. It only listens on your machine by default, with rate limiting and optional Cloudflare Turnstile for public setups.

- **Your queue stays small, and the right cases surface first.** Built-in limits — cooldowns, daily caps, per-target intervals — keep the queue from filling up with repeats. An optional scoring layer then ranks what's left from 0 to 100 based on who's reporting, their track record, and how detailed the report is; top cases get handled first, weak ones get a flag instead of a ban. Staff can review how well the scores matched their actual verdicts and tune the cutoffs. Off by default.

## Monitoring & alerts

- **Your Discord gets the pings you want.** New reports, verdict changes, and SLA alerts can be pushed to a Discord channel straight from the plugin — no bridge bot, no extra service.

- **Your deadlines get followed through, not just set.** Cases carry a priority level and a due time; when one slips, staff are reminded once, and an optional weekly digest rolls up everything that's overdue by priority, category, or team member.

- **Watched players get flagged the moment a report involves them.** Staff can follow any player: the next report that involves them lands as an instant notification. The per-player history page makes repeat offenders obvious without digging through old cases.

## Compatibility & extension

- **Runs on the cores your server already uses.** Twelve languages built in, rendered per player's client; works natively on Spigot, Paper, Purpur, Leaves, and Folia (1.20+, Java 17), including a guard for Paper 1.21's GUI changes.

- **Bedrock players get native forms; Java players keep the inventory menu.** Turn on the Bedrock option with Geyser + Floodgate and both sides coexist without stepping on each other. Off by default, and if Geyser is missing the feature just sits quietly unavailable.

- **It's easy to connect your existing tools.** A stable public API with events and hooks means your punishment, ban, or announcement plugins can read and act on cases without touching ReportDesk internals.

## Live in four steps

1. Drop the jar into `plugins/` and restart.
2. Players use `/report`; staff use `/reports`.
3. The console prints an `ACTION REQUIRED` banner — this is normal on first boot and just means your admin account was set up. Use the credentials inside to log in (default `http://localhost:8888/`).
4. Before going public: set `web-api.accounts`, change `bind`, and put it behind HTTPS. Everything else is `/reports reload` away.

## Boundaries & license

Single-server, file-based storage and human verdicts by default; optional cross-server sync for Velocity / BungeeCord networks via a shared folder (no database or proxy plugin needed). No support below 1.20. GPL-3.0-only. Source and full docs: <https://github.com/WilliamNexus/ReportDesk>

---

## Publishing checklist

- Category: Plugins (Moderation / Server Utility)
- Loaders: Paper, Purpur, Spigot, Folia, Leaves
- Game versions: 1.20+
- Environment: Server-side only · Java 17+
- Source: <https://github.com/WilliamNexus/ReportDesk>
- License: GPL-3.0-only
