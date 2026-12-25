# YTM test (throwaway)

A separate test app that answers one question: can a player of our own sign in to YouTube Music and play a song on
the head unit? It is not part of Auto Panel Launcher, shares no code with it, and never merges into `main`.

It uses [InnerTubeX](https://github.com/MetrolistGroup/innertubex), which is GPL-3.0, so everything in this folder is
GPL-3.0 too (see `LICENSE`). The launcher itself is not affected.

Use a spare Google account. YouTube's terms do not allow third-party players, and an account could be suspended.
The login stays in the app's own web view storage. The report never contains cookies, stream links or account names.
