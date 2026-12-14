package com.example.ollamaexample;

import java.util.ArrayList;

public final class ChatSession {
    final String id;
    String title;
    final ArrayList<ChatMessage> messages = new ArrayList<>();

    ChatSession(String id, String title) {
        this.id = id;
        this.title = title;
    }
}
