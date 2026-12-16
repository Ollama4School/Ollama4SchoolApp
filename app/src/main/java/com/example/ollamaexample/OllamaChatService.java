package com.example.ollamaexample;

import com.ollama4school.Ollama4School;
import com.ollama4school.OllamaOkHttpClient;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

final class OllamaChatService {
    void streamResponse(
            Ollama4School client,
            String systemPrompt,
            List<ChatMessage> history,
            OllamaOkHttpClient.StreamListener listener) throws IOException {
        ArrayList<OllamaOkHttpClient.Message> requestMessages = new ArrayList<>();
        if (systemPrompt != null && !systemPrompt.isEmpty()) {
            requestMessages.add(OllamaOkHttpClient.Message.system(systemPrompt));
        }
        for (ChatMessage message : history) {
            requestMessages.add(new OllamaOkHttpClient.Message(message.role, message.content));
        }
        client.pool().chatStream(client.getModel(), requestMessages, listener);
    }
}
