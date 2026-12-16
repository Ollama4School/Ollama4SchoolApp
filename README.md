# Ollama4SchoolApp

A sample Android chat app built with the [Ollama4School](https://github.com/Ollama4School/Ollama4School) library.

## Features

- **Automatic PC discovery & load balancing:** Finds Ollama PCs on the school Wi-Fi automatically and spreads questions across them via `OllamaPool`.
- **Streaming answers & collapsible thinking:** Streams responses word by word with a tappable **Thinking ▸ / ▾** section to view or hide the model's reasoning.
- **Saved chat history:** Switch between past conversations or start a new chat anytime.
- **Model picker:** Choose which model answers from the Settings tab; models loaded in memory are listed first.
- **Custom system prompt:** Adjust how the AI tutor behaves from the Settings tab.

## Getting started

1. Set up one or more school PCs using [Ollama4School](https://github.com/Ollama4School/Ollama4School) (see the [Server setup guide](https://ollama4school.gitbook.io/ollama4school/server-setup)).
2. Open this project in **Android Studio** and run it on an Android phone connected to the same Wi-Fi.

For library documentation, see the [Ollama4School manual](https://ollama4school.gitbook.io/ollama4school).
