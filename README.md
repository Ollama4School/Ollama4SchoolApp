# Ollama4SchoolApp

A sample Android chat app built with the [Ollama4School](https://github.com/Ollama4School/Ollama4School) library.

## Features

- **Automatic PC discovery & load balancing:** Finds Ollama PCs on the school Wi-Fi automatically and spreads questions across them via `OllamaPool`.
- **Streaming answers & collapsible thinking:** Streams responses word by word with a tappable **Thinking ▸ / ▾** section to view or hide the model's reasoning.
- **Saved chat history:** Switch between past conversations or start a new chat anytime.
- **Model picker:** Choose which model answers from the Settings tab; models loaded in memory are listed first.
- **A system prompt for each chat:** Every chat keeps its own system prompt. Tap **Chat prompt** above a chat to change how the AI behaves in that chat only. The prompt in the Settings tab is the default for new chats.
- **Android 17 ready:** Asks once for "local network" access (`ACCESS_LOCAL_NETWORK`), which Android 17 requires before an app targeting SDK 37 can reach the PCs. Without it, Android shows its own device picker and only one PC is found.

## Getting started

1. Set up one or more school PCs using [Ollama4School](https://github.com/Ollama4School/Ollama4School) (see the [Server setup guide](https://ollama4school.gitbook.io/ollama4school/server-setup)).
2. Open this project in **Android Studio** and run it on an Android phone connected to the same Wi-Fi.
3. On Android 17 and newer, tap **Allow** when the app asks to find nearby devices. If you tapped **Don't allow**, turn it on in Settings → Apps → School AI Chat → Permissions → Nearby devices.

For library documentation, see the [Ollama4School manual](https://ollama4school.gitbook.io/ollama4school).
