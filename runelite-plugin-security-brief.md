# RuneLite Plugin Ecosystem: Threat Model & Defensive Research Brief
**Author:** Mac Calarco (fevra.dev) | **Date:** June 2026 | **Classification:** Public Research / Good-Faith Disclosure

---

## Executive Summary

RuneLite is the dominant third-party OSRS client, with an install base conservatively estimated in the millions of active sessions. Its Plugin Hub operates on a **point-in-time trust model** — plugins are reviewed at initial PR merge, with follow-on updates receiving lighter scrutiny from a volunteer reviewer pool. This creates a measurable gap between the security guarantee implied to end users ("verified by RuneLite Developers") and the ongoing reality for popular, high-install-count plugins.

This brief maps the attack surface, identifies the highest-priority threat scenarios, evaluates existing mitigations, and proposes a purpose-built continuous monitoring tool — **RuneWatch** — that can be demonstrated to Jagex's security and game integrity teams as both a research proof-of-concept and a hiring signal.

---

## 1. Why This Matters at Scale

| Signal | Value |
|--------|-------|
| OSRS monthly active players | ~150,000–200,000 concurrent (Jagex internal figures) |
| RuneLite estimated share | ~85–90% of PC players |
| Plugin Hub plugins | 500+ indexed entries |
| Top plugins by install | Many exceed 100K installs |
| Jagex account value | GP markets, bond prices, max accounts fetching $500–$2,000+ on grey markets |

OSRS accounts are a high-value target relative to the trust players extend to installed plugins. The psychological dynamic is important: players who would never install random `.exe` files freely install Plugin Hub plugins because the "verified" label carries implicit safety guarantees. This gap between perceived and actual risk is the core of the problem.

---

## 2. Plugin Hub Architecture — How Trust is Established

The Plugin Hub uses an **external repository pointer model**:

```
runelite/plugin-hub/
  plugins/
    <plugin-name>          ← pointer file
      repository=https://github.com/<author>/<repo>
      commit=<sha>         ← pinned to a specific commit
```

When a plugin author wants to update their plugin, they open a PR to `runelite/plugin-hub` changing the `commit=` SHA to point to their new code. A RuneLite maintainer reviews the diff and merges.

**Existing mitigations RuneLite has implemented:**
- SHA256 hash verification via Gradle dependency verification for any non-transitive external JARs
- Point-in-time code review by trusted maintainers before each commit pointer change
- Plugins run in the same JVM as the client but with no formal sandbox (no SecurityManager enforcement in modern Java)
- "Use at your own risk" disclosure on the Plugin Hub UI

These are real controls. The dependency hash verification in particular is solid and explicitly designed against supply chain attacks on JAR dependencies. The gap is not in the declared dependency pipeline — it's elsewhere.

---

## 3. Attack Surface Map

### 3.1 Developer Account Compromise (HIGH PRIORITY)

**The scenario:** A GitHub account belonging to a popular plugin developer is compromised via phishing, credential stuffing, or session token theft. The attacker commits malicious code to the developer's repo, then submits a routine-looking update PR to `runelite/plugin-hub`.

**Why the review may not catch it:**
- Established plugins with good track records receive proportionally less scrutiny per update
- The diff shown in the PR is limited to what changed between commits — a large feature update with an embedded payload buried in utility code may not trigger immediate suspicion
- Reviewer bandwidth is finite; 500+ plugins means update velocity is high

**Impact:** Any plugin with 50K+ installs represents a potential mass compromise event. A keylogger or session token exfiltration payload running inside the RuneLite JVM has access to everything the client touches.

**What a compromised plugin can access:**
- Keyboard input (bank PIN interception via KeyEvent listeners)
- Clipboard contents (users frequently paste passwords, seed phrases if they play crypto games, etc.)
- Filesystem access at JVM permission level (reading `~/.runelite/`, session tokens, Jagex account credentials cached by the launcher)
- Network calls (exfiltrate to attacker-controlled endpoint; blends in with legitimate plugin telemetry)
- Screen captures via `Robot.createScreenCapture()`

### 3.2 Steganographic and Binary Asset Payloads (MEDIUM-HIGH PRIORITY)

**The scenario:** This is the exact vector you identified from the GitHub PDF/image steganography pattern. Plugin repos commit image assets (sprite sheets, icons, map overlays) that are not subject to the same line-by-line code review as Java source files. A reviewer scanning Java diffs is unlikely to perform steganographic analysis on PNG assets committed in the same PR.

**Mechanics:**
- Payload encoded into image LSBs, extracted at runtime by seemingly innocuous `BufferedImage` processing code
- PDF assets (help docs, changelogs committed to the repo) could carry similar payloads
- The extraction code can be obfuscated as normal image manipulation — filtering, scaling, overlay rendering

**Existing gap:** Gradle dependency verification covers declared JAR dependencies. It does not cover binary blobs committed directly to the plugin's Git repository, including images, fonts, or resource files.

**Detection approach:** LSB entropy analysis on committed binary assets; steganalysis tools (stegdetect, zsteg equivalents) run against all non-code files in PRs.

### 3.3 Time-Delayed / Conditional Execution

**The scenario:** Code that passes initial review but activates under specific conditions not easily reproducible during the review window.

**Examples:**
- Activates after a configured date (e.g., 60 days post-merge when scrutiny has faded)
- Activates only when a certain account value threshold is detected (high-value target discrimination)
- Activates only when specific in-game areas are visited (max-level content areas correlate with high-value accounts)
- Activates on a random sample of users (limits exposure for detection)

**Detection approach:** Static analysis for conditional branches that reference `System.currentTimeMillis()`, external config fetches, or random sampling patterns in non-UI code paths.

### 3.4 The "Bot Detection" Plugin: Live Telemetry as Attack Vector

One Plugin Hub entry explicitly sends "nearby player information to a third-party machine learning algorithm, trained with data provided by Jagex Moderators." This is documented and user-consented — but it demonstrates that data exfiltration pipelines from the plugin context to external servers are **already a normalized pattern that users accept**.

A malicious plugin mimicking this pattern (external API calls with obfuscated payloads) would be visually indistinguishable to a non-deep-inspection reviewer. The network call looks like telemetry; the payload contains session tokens.

### 3.5 GitHub Actions Pipeline Poisoning

**The scenario:** Plugin repos often use GitHub Actions for CI. A compromised developer account, or a malicious PR to a plugin's own repo from a contributor, can modify the `.github/workflows/` configuration.

**What a malicious workflow can do:**
- Exfiltrate repository secrets during build
- Inject malicious bytecode into compiled JARs before the build artifact is committed
- The commit hash pointed to by plugin-hub points to source; but if the build process itself is compromised, what gets served to users via `repo.runelite.net` may differ from what reviewers audited

**Note:** This requires understanding how RuneLite's build pipeline actually assembles Plugin Hub JARs from the pointed commits. This is worth a dedicated analysis pass.

### 3.6 Side-Loaded Plugin Directory

The `~/.runelite/sideloaded-plugins/` directory is the developer mode vector. While it requires explicit enablement, social engineering via plugin "beta" releases distributed as JAR files is a known attack pattern in the OSRS community. This is outside the Plugin Hub trust model entirely — but it represents a user-facing surface that Jagex/RuneLite currently provide no tooling to audit.

### 3.7 Dependency Confusion / Namespace Attacks

Though RuneLite's Gradle verification covers declared dependency hashes, the initial bootstrap of that verification file can itself be a target. A first-time addition of a new dependency requires a maintainer to manually verify the hash — but the process of generating the initial metadata (`./gradlew --write-verification-metadata sha256`) fetches from the configured repository. A dependency confusion attack targeting the namespace between what the verification template lists and what a Maven repo serves could subvert this.

---

## 4. Gap Analysis: What Existing Controls Miss

| Control | What it Covers | What it Misses |
|---------|---------------|----------------|
| PR code review (human) | Logic at merge time | Post-merge upstream repo changes, payload sophistication at scale |
| Gradle dep hash verification | Declared JAR deps | Binary assets in repo, build pipeline integrity, sideloaded JARs |
| "Use at your own risk" disclosure | Legal liability | User understanding of actual risk model |
| Plugin Hub pointer model | Specific commit audited | Developer account compromise pushing new commits |
| GitHub Actions defaults | Nothing actively | Pipeline poisoning, secret exfiltration during CI |

**Core finding:** The existing model is solid for initial onboarding of malicious actors. The gap is in **ongoing trust maintenance** — particularly for established plugins where reviewer attention naturally decreases over time, and for non-code assets that escape static analysis entirely.

---

## 5. Proposed Tool: RuneWatch

**Concept:** A continuous monitoring daemon / GitHub Action that watches the `runelite/plugin-hub` repository and all referenced plugin repos, flagging changes that match malicious behavioral patterns before they reach the production Plugin Hub.

**Architecture:**

```
RuneWatch
├── Hub Monitor         ← watches plugin-hub PRs/commits for new commit= pointers
├── Repo Diff Analyzer  ← fetches diff between old and new pinned commits
│   ├── Static Analyzer (Java AST)
│   │   ├── Network exfiltration patterns (Socket, HttpClient, URL.openConnection)
│   │   ├── Input capture (KeyListener, Robot, Clipboard)
│   │   ├── Filesystem access outside .runelite/ scope
│   │   ├── Reflection/ClassLoader abuse
│   │   ├── Conditional time/value logic in non-UI paths
│   │   └── Obfuscation indicators (single-char identifiers, heavy string encoding)
│   ├── Asset Analyzer
│   │   ├── LSB entropy analysis on PNG/JPEG/GIF
│   │   ├── PDF structure analysis
│   │   └── Binary blob detection in non-standard locations
│   └── Workflow Analyzer
│       ├── GitHub Actions change detection
│       └── New secret/env access patterns
├── SARIF Output        ← integrates with GitHub Security tab / review tooling
└── Alert Layer         ← Discord webhook / email / GH issue creation
```

**Key differentiators vs. existing Plugin Hub review:**
- Runs on every commit pointer change automatically (no reviewer bandwidth dependency)
- Performs steganalysis on binary assets (not currently done)
- Produces machine-readable SARIF findings reviewers can act on
- Maintains historical baselines per plugin for behavioral drift detection

**Integration point with existing work:** This is a focused extension of GitExpose. The 162+ malicious file path patterns and 28 pattern types in GitExpose translate directly — the RuneWatch Java AST analyzer is a specialized module targeting the RuneLite JVM context's specific dangerous APIs. SARIF output is already implemented in GitExpose.

---

## 6. Development Roadmap (Demo-Ready Scope)

**Phase 1 — Static Analysis Core (demo-ready)**
- Python or Rust script that takes two commit SHAs and diffs all `.java` files
- AST parse via `javalang` (Python) or `tree-sitter-java` 
- Pattern library: network calls, input capture, reflection abuse, clipboard access
- SARIF output matching GitExpose schema

**Phase 2 — Asset Steganalysis**
- Integrate `stegdetect` or implement LSB entropy scorer for PNG/JPEG
- Flag binary commits that statistically deviate from expected plugin asset profiles

**Phase 3 — Plugin Hub Integration**
- GitHub Actions workflow that triggers on `runelite/plugin-hub` PR events (or scheduled scan of all entries)
- Bot that posts findings as PR review comments

**Phase 4 — Behavioral Drift Dashboard**
- Per-plugin historical baseline
- Trend alerts when a plugin's API surface suddenly expands

---

## 7. Approaching Jagex

### 7.1 Who to Contact

Jagex is headquartered in Cambridge, UK. Their HackerOne page exists but is community-curated — not a formal bounty program. There is no dedicated security disclosure email publicly documented.

**Recommended channels (in order):**
1. **LinkedIn → Game Integrity / Security team members** — Search "Jagex game integrity" or "Jagex security engineer." This is a Cambridge studio; staff are findable.
2. **security@jagex.com** — Try this standard address even if not publicly confirmed; it's the industry convention.
3. **RuneLite GitHub** — Open an issue on `runelite/runelite` tagged `[Security]` with a summary and a request to engage privately. The RuneLite maintainers have a working relationship with Jagex.
4. **OSRS Reddit / mod mail** — Less professional but Jagex Mods actively monitor; can escalate to internal security contacts.

### 7.2 Framing the Outreach

**What this is NOT:**
- A bug bounty submission (there's no formal program)
- A disclosure of a specific exploit (you haven't weaponized anything)
- A demand for compensation

**What this IS:**
- A proactive threat model + tooling demonstration from someone who understands both the ecosystem and adversarial tooling
- A pitch for a working relationship — consulting, contractor, or full-time

**Key message to lead with:**
> "I've mapped the attack surface of the Plugin Hub from an adversary's perspective and built tooling to monitor it continuously. I'd like to share this with your team in good faith before publishing it."

The phrase "before publishing" creates constructive urgency without being a threat — it's the standard responsible disclosure framing.

### 7.3 What to Bring to the Meeting

1. **This threat model brief** (sanitized, no weaponized PoC)
2. **A live RuneWatch demo** — even Phase 1 (diff analyzer + SARIF output on a synthetic malicious plugin commit) is compelling
3. **Your existing portfolio** — GitExpose, Vigil's Sigma rules, Lure's detection library — all demonstrate you can build and maintain production-grade security tooling, not just write reports
4. **A specific ask** — don't leave it vague. Options:
   - "Would Jagex be open to integrating a scanner like this into the Plugin Hub PR review process?"
   - "I'm actively looking for security engineering roles — is there a fit on your game integrity or platform security team?"

### 7.4 What Makes This Compelling to Jagex Specifically

Jagex has historically been reactive on third-party client security (they banned multiple clients before eventually partnering with RuneLite). Their "Game Integrity Roadmap" announced for RS25 (2026) signals active investment in this space. Showing up with a specific, scoped tool that monitors their biggest third-party ecosystem risk — with no prior exploit, no drama, no public disclosure first — positions you as exactly the kind of researcher they want inside the tent rather than outside it.

The player-base scale makes this high-visibility internally. A compromise of a top-10 Plugin Hub plugin would be a major PR incident for Jagex. Demonstrating you understand that and built something to prevent it is a much stronger pitch than a generic cover letter.

---

## 8. Competitive Differentiators / Why This Isn't Already Done

- RuneLite maintainers are **volunteer game developers**, not security researchers. They do good work but don't have a threat-modeling background or dedicated steganalysis tooling.
- The Plugin Hub lacks any **continuous monitoring** — everything is reactive to PRs.
- **No one is watching the plugin repos themselves** between update PRs. A developer could push a dozen commits to their own repo in preparation for a malicious update, and nothing triggers until they open the plugin-hub PR.
- The **asset steganalysis gap** is essentially unaddressed in the current model.

---

## 9. Next Steps

| Priority | Action |
|----------|--------|
| 1 | Build Phase 1 RuneWatch (Java diff + AST pattern matching + SARIF) — target 1 week |
| 2 | Run against a selection of high-install Plugin Hub plugins as validation |
| 3 | Write public-facing one-pager (non-technical) for Jagex outreach |
| 4 | Identify 2-3 specific Jagex Game Integrity or Platform Security LinkedIn contacts |
| 5 | Draft outreach email / LinkedIn message (use responsible disclosure framing) |
| 6 | If no response in 30 days, consider publishing threat model (without weaponized PoC) to demonstrate competence publicly |

---

## Appendix: RuneLite Plugin JVM API Danger Zones

Specific Java APIs to flag in the static analyzer:

```java
// Network exfiltration
java.net.Socket
java.net.URL.openConnection()
java.net.HttpURLConnection
java.net.http.HttpClient          // Java 11+
okhttp3.*                         // common third-party HTTP client

// Input capture
java.awt.event.KeyListener
java.awt.Robot.createScreenCapture()
java.awt.Toolkit.getDefaultToolkit().getSystemClipboard()

// Filesystem access
java.io.FileInputStream / FileOutputStream
java.nio.file.Files.read*()
java.nio.file.Paths.get(System.getProperty("user.home"))  // home dir access

// Reflection / classloader abuse
java.lang.reflect.Method.invoke()
java.lang.ClassLoader.loadClass()
sun.misc.Unsafe                   // red flag

// Steganography extraction patterns (runtime)
BufferedImage.getRGB() in loops combined with bitwise ops
```

---

*Research compiled for good-faith disclosure purposes. No exploits developed or deployed. All findings based on public architecture documentation, source code review of open repositories, and threat modeling methodology.*
