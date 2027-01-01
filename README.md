# Stream Utils (Fabric 1.21.11)

## Get the jar
1. Make a GitHub repository and upload everything in this folder, including `.github`.
2. Open the Actions tab and wait for "build".
3. Download `streamutils-jar`, and put the jar (not the -sources one) in `mods` with Fabric API.

If the build fails, copy the red error lines back to Claude.

## Twitch
1. At dev.twitch.tv/console/apps register an app. Client type: Public.
2. In game: `/stream login YOUR_CLIENT_ID`, then open the link shown in chat and approve the code.
   It connects to the chat of the account that approves. Log in again after restarting the game.

## Giveaway
`/stream giveaway open`, viewers type `!join MinecraftName`, then `/stream giveaway draw`.
Also `list` and `cancel`.

## Auction
`/stream auction start Diamond sword`, viewers type `!bid 500`, then `/stream auction end`.
Bids are plain numbers. Nothing is charged or checked against a balance.

## Spotify
Create an app at developer.spotify.com with redirect URI `http://127.0.0.1:8888/callback`.
`/stream spotify login YOUR_CLIENT_ID`, then `play`, `pause`, `next`, `now`. Viewers can type `!song`.
Playback control needs Premium.

Client IDs are not passwords, but avoid showing login codes on stream.
