# The Bugfield Android app, English: what only the app says. The rest comes from the PC
# launcher's launcher.ftl. Every id here starts with "app-".

# "Bugfield" names the app and the servers; it is not translated.

## The login card

app-register = Register
app-show = Show
app-hide = Hide
app-show-password = Show password
app-hide-password = Hide password
# The button that starts the game once logged in.
app-start = Start
app-accounts = Accounts
# The account the app is logged in to on this server.
app-signed-in-as = Signed in as { $name }

## The server list

app-offline = Offline
# A server where the game logs in with its own login window, not the app's.
app-game-login = Game login
app-game-login-note = This server uses the game's own login.
app-checking = Checking…
app-add-address = Add address…
app-address-hint = host or host:port
app-bad-address = That does not read as a server address.
app-no-servers = No servers are listed. Add one by its address.
app-close-bugfield = Close Bugfield
# Picking another server while the game runs: the game cannot change servers.
app-reopen-for = The game is already connected to its server. Bugfield will close: open it again to play on { $server }.

## Problems

app-no-service = This server does not take app logins.
app-no-relay = Bugfield could not open its connection for the game. Close other apps and try again.

## App updates (a newer Bugfield app on the server's update host)

app-update-ready = A new version of Bugfield is ready.
# The button that downloads and installs the new version.
app-update = Update
app-update-downloading = Downloading the update… { $percent }%
# Android asks the player to confirm; Bugfield closes once it is installed.
app-update-installing = Installing the update…
app-update-unreachable = The update could not be downloaded. Check your connection and try again.
app-update-damaged = The update arrived damaged. Try again.
# The player turned down Android's question.
app-update-not-installed = The update was not installed.
app-update-install-failed = The update could not be installed: { $why }
app-try-again = Try again

## The game's files (downloaded once, before the game first starts)

# $size: "2.3 GB".
app-files-needed = The game needs { $size } more before it can start.
app-files-wifi = Use Wi-Fi if you can. The rest of the game follows while you play.
app-files-download = Download
app-files-downloading = Downloading the game… { $done } of { $size }
app-files-keep-open = Keep Bugfield open. If the download stops, it goes on from where it was.
app-files-pause = Pause
# Bugfield closes and opens again by itself.
app-files-ready = The game is ready. Bugfield opens again now.
app-files-unreachable = The download stopped. Check your connection and try again.
app-files-not-offered = This server does not offer the game's files.
app-files-damaged = A file kept arriving damaged. Try again.
app-files-no-room = There is too little free space: the game needs { $size } now, and about 9 GB later.
