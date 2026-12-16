package com.example.ollamaexample;

import java.util.ArrayList;

public final class ChatSession {
    final String id;
    String title;
    /** How the AI should behave in this chat. Each chat has its own. */
    String systemPrompt;
    final ArrayList<ChatMessage> messages = new ArrayList<>();

    ChatSession(String id, String title, String systemPrompt) {
        this.id = id;
        this.title = title;
        this.systemPrompt = systemPrompt;
    }
}
