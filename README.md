# GhostPulse_ Auctions (Minecraft 1.21.11, Fabric)
Status: source only. It has NOT been compiled or tested.

## Get the JAR (GitHub, no installs)
1. Create a GitHub repository and upload the CONTENTS of this folder, including `.github`
   (if the upload skips it, use Add file > Create new file, name it `.github/workflows/build.yml`, and paste).
2. Actions tab > build > Run workflow.
3. Download the `GhostPulse_Auctions` artifact and unzip it. Use the jar without `-sources` in its name.

Or locally: install JDK 21 and Gradle 9.2.1, then run `gradle build`. The jar lands in `build/libs/`.

## Install
Install Fabric Loader 0.18.1+ for 1.21.11. Put the mod jar and Fabric API (1.21.11) in `.minecraft/mods`.

## Use
HOME opens the menu (rebind under Options > Controls > GhostPulse_ Auctions; unbind any other action on the same key).
Payment pattern: `config/ghostpulse_payment_regex.txt` (restart after editing).
The in-game display shows the top 3. Each server message is counted once; identical repeat payments all count.

## Build commands
Needs JDK 21 (`java -version`), Gradle 9.2.1 and internet. No Gradle wrapper is included.

Install Gradle: download `gradle-9.2.1-bin.zip` from https://gradle.org/releases/, unzip it,
and add its `bin` folder to PATH. Check with `gradle -v`. Then, in this folder:

    gradle wrapper --gradle-version 9.2.1
    .\gradlew.bat build      (Windows)
    ./gradlew build          (macOS/Linux)

Success prints BUILD SUCCESSFUL and creates `build/libs/GhostPulse_Auctions-1.0.0.jar`.

## Test payment detection safely
1. Join DonutSMP with a trusted player and start a 1 minute auction.
2. Ask them to pay you the smallest amount allowed. Their total should appear once.
3. Have them pay the same amount again. The total should double.
4. Ask them to type `Name paid you 1B` in public chat. The leaderboard must not change.
If a real payment is missed, copy its line from `logs/latest.log`, edit
`config/ghostpulse_payment_regex.txt`, restart, and repeat steps 1-4.
Keep `^` and `$`, and include only the server's exact prefix. A loose pattern can count fake messages.

## Limits
- The mod reads server system messages only. It cannot prove who caused a message, so a server
  format that lets players produce a bare payment line could fool it.
- It does NOT refund losing bidders. Tell bidders the refund terms before starting.
- DonutSMP rule compliance has not been verified. Check the current rules or ask staff first.
