package com.example.ollamaexample;

import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.provider.Settings;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.inputmethod.EditorInfo;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import android.util.Log;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.button.MaterialButton;
import com.ollama4school.Ollama4School;
import com.ollama4school.OllamaOkHttpClient;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public class MainActivity extends AppCompatActivity {

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final OllamaChatService chatService = new OllamaChatService();
    private volatile Ollama4School ai;
    private volatile boolean destroyed;

    private TextView status;
    private EditText input;
    private EditText systemPromptInput;
    private Spinner modelSpinner;
    private List<Ollama4School.ModelInfo> modelOptions = new ArrayList<>();
    private LinearLayout messages;
    private LinearLayout chatHistoryList;
    private ScrollView chatScroll;
    private MaterialButton chatTab;
    private MaterialButton historyTab;
    private MaterialButton settingsTab;
    private View chatContent;
    private View historyContent;
    private View settingsContent;
    private MaterialButton sendButton;
    private MaterialButton stopButton;
    private MaterialButton newChatButton;
    private MaterialButton saveSettingsButton;
    private MaterialButton refreshButton;

    private boolean busy;
    private boolean streaming;
    private boolean connectionAttemptInProgress;
    private volatile boolean stopRequested;
    private String connectedStatus;
    /** Prompt new chats start with (Settings tab). Each chat keeps its own copy in ChatSession. */
    private String defaultSystemPrompt;
    private TextView chatPromptPreview;
    private MaterialButton editChatPromptButton;
    private ChatHistoryManager chatHistory;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());
        setContentView(R.layout.activity_main);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (view, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            view.setPadding(systemBars.left, systemBars.top, systemBars.right,
                    Math.max(systemBars.bottom, ime.bottom));
            return insets;
        });

        status = findViewById(R.id.status);
        input = findViewById(R.id.input);
        systemPromptInput = findViewById(R.id.system_prompt);
        modelSpinner = findViewById(R.id.model_spinner);
        messages = findViewById(R.id.messages);
        chatHistoryList = findViewById(R.id.chat_history_list);
        chatScroll = findViewById(R.id.chat_scroll);
        chatTab = findViewById(R.id.chat_tab);
        historyTab = findViewById(R.id.history_tab);
        settingsTab = findViewById(R.id.settings_tab);
        chatContent = findViewById(R.id.chat_content);
        historyContent = findViewById(R.id.history_content);
        settingsContent = findViewById(R.id.settings_content);
        sendButton = findViewById(R.id.send);
        stopButton = findViewById(R.id.stop);
        newChatButton = findViewById(R.id.new_chat);
        saveSettingsButton = findViewById(R.id.save_settings);
        refreshButton = findViewById(R.id.refresh_pcs);

        SharedPreferences preferences = getPreferences(MODE_PRIVATE);
        defaultSystemPrompt = preferences.getString(
                getString(R.string.system_prompt_preference), getString(R.string.default_system_prompt));
        ChatHistoryRepository historyRepository = new ChatHistoryRepository(
                preferences,
                getString(R.string.chat_history_preference),
                getString(R.string.current_chat_preference));
        try {
            chatHistory = new ChatHistoryManager(historyRepository, getString(R.string.new_chat),
                    defaultSystemPrompt);
        } catch (org.json.JSONException e) {
            Log.e("MainActivity", "Could not load chat history", e);
            Toast.makeText(this, R.string.chat_history_load_failed, Toast.LENGTH_LONG).show();
            preferences.edit()
                    .remove(getString(R.string.chat_history_preference))
                    .remove(getString(R.string.current_chat_preference))
                    .apply();
            try {
                chatHistory = new ChatHistoryManager(historyRepository, getString(R.string.new_chat),
                    defaultSystemPrompt);
            } catch (org.json.JSONException retryError) {
                throw new IllegalStateException("Could not initialize chat history", retryError);
            }
        }
        systemPromptInput.setText(defaultSystemPrompt);
        chatPromptPreview = findViewById(R.id.chat_prompt_preview);
        editChatPromptButton = findViewById(R.id.edit_chat_prompt);
        editChatPromptButton.setOnClickListener(view -> editChatPrompt());
        chatTab.setOnClickListener(view -> showPage(chatContent));
        historyTab.setOnClickListener(view -> {
            renderChatHistory();
            showPage(historyContent);
        });
        settingsTab.setOnClickListener(view -> showPage(settingsContent));
        saveSettingsButton.setOnClickListener(view -> saveSettings());
        renderMessages();
        renderChatHistory();
        showPage(chatContent);
        sendButton.setOnClickListener(view -> sendQuestion());
        stopButton.setOnClickListener(view -> stopResponse());
        newChatButton.setOnClickListener(view -> startNewChat());
        refreshButton.setOnClickListener(view -> connectWithPermission());
        input.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                sendQuestion();
                return true;
            }
            return false;
        });

        status.setText(R.string.status_connecting);
        connectWithPermission();
    }

    // ---------------------------------------------------------------- local network permission
    // Android 17+ blocks apps (targeting SDK 37) from talking to PCs on the local network until
    // the user allows it. Without the permission Android shows its own "choose a device" picker
    // and the app finds at most one PC. Ask once, then search for every PC.

    private final ActivityResultLauncher<String[]> localNetworkPermission =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(),
                    result -> {
                        if (Ollama4School.hasLocalNetworkPermission(this)) {
                            connect();
                        } else {
                            showPermissionNeeded();
                        }
                    });

    /** Asks for local network access if it is still missing, then connects. */
    private void connectWithPermission() {
        String[] missing = Ollama4School.missingPermissions(this);
        if (missing.length == 0) {
            connect();
        } else {
            localNetworkPermission.launch(missing);
        }
    }

    private void showPermissionNeeded() {
        // After the second "Don't allow" Android stops showing the prompt: send the user to Settings.
        boolean canAskAgain = shouldShowRequestPermissionRationale(Ollama4School.LOCAL_NETWORK_PERMISSION);
        status.setText(canAskAgain ? R.string.status_permission_needed : R.string.status_permission_settings);
        status.setClickable(true);
        status.setOnClickListener(view -> {
            if (Ollama4School.hasLocalNetworkPermission(this)) {
                connect();
            } else if (canAskAgain) {
                connectWithPermission();
            } else {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", getPackageName(), null)));
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Back from Settings with the permission turned on: connect without another tap.
        if (ai == null && !connectionAttemptInProgress
                && Ollama4School.missingPermissions(this).length == 0
                && getString(R.string.status_permission_settings).contentEquals(status.getText())) {
            connect();
        }
    }

    private void connect() {
        if (connectionAttemptInProgress || destroyed || busy) {
            return;
        }

        connectionAttemptInProgress = true;
        status.setText(R.string.status_searching_pcs);
        status.setOnClickListener(null);
        updateControls();

        io.execute(() -> {
            try {
                Ollama4School client = ai;
                final boolean firstConnect = client == null;
                if (client != null) {
                    client.refreshServers(this);
                } else {
                    client = Ollama4School.connect(this);
                    if (destroyed) {
                        client.cancel();
                        return;
                    }
                    ai = client;
                }

                Ollama4School activeClient = client;
                runOnUiThread(() -> {
                    if (destroyed) {
                        return;
                    }
                    connectedStatus = getString(R.string.status_connected, activeClient.getServers().size());
                    status.setText(connectedStatus);
                    connectionAttemptInProgress = false;
                    updateControls();
                });

                if (firstConnect) {
                    // connect() returns right after the first PC answers; look again, more
                    // thoroughly, so PCs that answered a moment later are used as well.
                    try {
                        activeClient.refreshServers(this);
                        runOnUiThread(() -> {
                            if (!destroyed && !connectionAttemptInProgress && !busy) {
                                connectedStatus = getString(R.string.status_connected,
                                        activeClient.getServers().size());
                                status.setText(connectedStatus);
                            }
                        });
                    } catch (IOException ignored) {
                        // keep the PCs we already have
                    }
                }
                loadModels(activeClient);
            } catch (IOException e) {
                Log.e("MainActivity", "connect() failed", e);
                runOnUiThread(() -> {
                    if (destroyed) {
                        return;
                    }
                    connectionAttemptInProgress = false;
                    if (ai == null) {
                        status.setText(getString(R.string.status_connection_failed, e.getMessage()));
                    } else {
                        status.setText(getString(R.string.status_refresh_failed, e.getMessage()));
                    }
                    status.setOnClickListener(view -> connectWithPermission());
                    status.setClickable(true);
                    updateControls();
                });
            }
        });
    }

    /** Fills the model picker: models loaded in memory first, then the rest alphabetically. Runs on the io thread. */
    private void loadModels(Ollama4School client) {
        final List<Ollama4School.ModelInfo> models;
        try {
            models = client.listModels();
        } catch (IOException e) {
            Log.w("MainActivity", "Could not list models", e);
            return;
        }
        if (models.isEmpty()) {
            return;
        }
        String saved = getPreferences(MODE_PRIVATE).getString(getString(R.string.model_preference), null);
        runOnUiThread(() -> {
            if (destroyed) {
                return;
            }
            modelOptions = models;
            List<String> labels = new ArrayList<>();
            int savedIndex = -1;
            int currentIndex = -1;
            for (int i = 0; i < models.size(); i++) {
                Ollama4School.ModelInfo info = models.get(i);
                labels.add(info.loaded ? getString(R.string.model_loaded_suffix, info.name) : info.name);
                if (info.name.equals(saved)) {
                    savedIndex = i;
                }
                if (info.name.equals(client.getModel())) {
                    currentIndex = i;
                }
            }
            // the user's choice, else what the library picked (the loaded model), else the top entry
            int selected = savedIndex >= 0 ? savedIndex : (currentIndex >= 0 ? currentIndex : 0);
            client.setModel(models.get(selected).name);
            modelSpinner.setOnItemSelectedListener(null);
            modelSpinner.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, labels));
            modelSpinner.setSelection(selected, false);
            modelSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                @Override
                public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                    String name = modelOptions.get(position).name;
                    if (name.equals(client.getModel())) {
                        return;
                    }
                    client.setModel(name);
                    getPreferences(MODE_PRIVATE).edit()
                            .putString(getString(R.string.model_preference), name)
                            .apply();
                }

                @Override
                public void onNothingSelected(AdapterView<?> parent) { }
            });
        });
    }

    private void sendQuestion() {
        String question = input.getText().toString().trim();
        Ollama4School client = ai;
        ChatSession session = chatHistory.getCurrentChat();
        if (question.isEmpty() || client == null || session == null || busy) {
            return;
        }

        input.setText("");
        addToChatHistory(session, "user", question, "");
        renderChatHistory();
        addMessage(getString(R.string.role_you), question, "", true);
        MessageViews answerViews = addMessage(getString(R.string.role_ai), "", "", false);
        AtomicBoolean firstToken = new AtomicBoolean(true);
        StringBuilder responseText = new StringBuilder();
        StringBuilder thinkingText = new StringBuilder();
        List<ChatMessage> requestHistory = new ArrayList<>(session.messages);
        String chatPrompt = session.systemPrompt;
        stopRequested = false;
        busy = true;
        streaming = true;
        status.setText(R.string.status_thinking);
        updateControls();

        io.execute(() -> {
            try {
                chatService.streamResponse(client, chatPrompt, requestHistory,
                        new OllamaOkHttpClient.StreamListener() {
                    @Override
                    public void onContent(String token) {
                        responseText.append(token);
                        runOnUiThread(() -> {
                            if (destroyed) {
                                return;
                            }
                            boolean followLatest = isNearBottom();
                            if (firstToken.getAndSet(false)) {
                                answerViews.body.setText(token);
                            } else {
                                answerViews.body.append(token);
                            }
                            if (followLatest) {
                                scrollToLatest();
                            }
                        });
                    }

                    @Override
                    public void onThinking(String token) {
                        thinkingText.append(token);
                        runOnUiThread(() -> {
                            if (!destroyed) {
                                status.setText(R.string.status_thinking);
                                if (answerViews.thinkingToggle != null && answerViews.thinkingBody != null) {
                                    boolean followLatest = isNearBottom();
                                    answerViews.thinkingToggle.setVisibility(View.VISIBLE);
                                    answerViews.thinkingBody.append(token);
                                    if (followLatest) {
                                        scrollToLatest();
                                    }
                                }
                            }
                        });
                    }
                });
                runOnUiThread(() -> {
                    if (destroyed) {
                        return;
                    }
                    addToChatHistory(session, "assistant", responseText.toString(), thinkingText.toString().trim());
                    if (answerViews.thinkingBody != null) {
                        answerViews.thinkingBody.setText(thinkingText.toString().trim());
                    }
                    renderChatHistory();
                    String lastServer = client.getLastServer();
                    status.setText(lastServer != null
                            ? getString(R.string.status_answered_by, lastServer)
                            : getString(R.string.status_ready));
                    finishRequest();
                });
            } catch (IOException e) {
                runOnUiThread(() -> {
                    if (destroyed) {
                        return;
                    }
                    String message = stopRequested
                            ? getString(R.string.response_stopped)
                            : getString(R.string.response_failed, e.getMessage());
                    if (firstToken.get()) {
                        answerViews.body.setText(message);
                    } else {
                        answerViews.body.append("\n\n" + message);
                    }
                    status.setText(R.string.status_ready);
                    finishRequest();
                    scrollToLatest();
                });
            }
        });
    }

    private void stopResponse() {
        Ollama4School client = ai;
        if (!streaming || client == null) {
            return;
        }
        stopRequested = true;
        status.setText(R.string.status_stopping);
        client.cancel();
    }

    private void startNewChat() {
        if (busy) {
            return;
        }

        try {
            chatHistory.createChat();
        } catch (org.json.JSONException e) {
            reportChatHistorySaveFailure(e);
        }
        renderMessages();
        renderChatHistory();
        showPage(chatContent);
    }

    private void showPage(View page) {
        chatContent.setVisibility(page == chatContent ? View.VISIBLE : View.GONE);
        historyContent.setVisibility(page == historyContent ? View.VISIBLE : View.GONE);
        settingsContent.setVisibility(page == settingsContent ? View.VISIBLE : View.GONE);
        setTabAppearance(chatTab, page == chatContent);
        setTabAppearance(historyTab, page == historyContent);
        setTabAppearance(settingsTab, page == settingsContent);
    }

    private void setTabAppearance(MaterialButton tab, boolean selected) {
        tab.setSelected(selected);
        tab.setBackgroundTintList(ColorStateList.valueOf(selected ? 0xFF31558E : 0xFFE8ECF4));
        int fg = selected ? 0xFFFFFFFF : 0xFF31558E;
        tab.setTextColor(fg);
        tab.setIconTint(ColorStateList.valueOf(fg));
    }

    private void switchChat(String chatId) {
        if (busy) {
            return;
        }
        try {
            chatHistory.selectChat(chatId);
        } catch (org.json.JSONException e) {
            reportChatHistorySaveFailure(e);
        } catch (IllegalArgumentException e) {
            Log.e("MainActivity", "Could not switch chat", e);
            return;
        }
        renderMessages();
        renderChatHistory();
        showPage(chatContent);
    }

    /** Opens an editor for the current chat's own system prompt. */
    private void editChatPrompt() {
        ChatSession session = chatHistory.getCurrentChat();
        if (session == null || busy) {
            return;
        }
        EditText editor = new EditText(this);
        editor.setText(session.systemPrompt);
        editor.setHint(R.string.system_prompt_hint);
        editor.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        editor.setMinLines(3);
        editor.setMaxLines(8);
        editor.setGravity(Gravity.TOP | Gravity.START);
        LinearLayout frame = new LinearLayout(this);
        frame.setPadding(dp(20), dp(8), dp(20), 0);
        frame.addView(editor, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        new AlertDialog.Builder(this)
                .setTitle(R.string.chat_prompt_dialog_title)
                .setMessage(R.string.chat_prompt_dialog_message)
                .setView(frame)
                .setPositiveButton(R.string.chat_prompt_save, (dialog, which) ->
                        saveChatPrompt(session, editor.getText().toString().trim()))
                .setNeutralButton(R.string.chat_prompt_reset, (dialog, which) ->
                        saveChatPrompt(session, chatHistory.getDefaultSystemPrompt()))
                .setNegativeButton(R.string.chat_prompt_cancel, null)
                .show();
    }

    private void saveChatPrompt(ChatSession session, String prompt) {
        try {
            chatHistory.setSystemPrompt(session, prompt);
        } catch (org.json.JSONException e) {
            reportChatHistorySaveFailure(e);
        }
        updateChatPromptPreview();
    }

    private void updateChatPromptPreview() {
        ChatSession session = chatHistory.getCurrentChat();
        String prompt = session == null ? null : session.systemPrompt;
        chatPromptPreview.setText(prompt == null || prompt.isEmpty()
                ? getString(R.string.chat_prompt_empty)
                : getString(R.string.chat_prompt_preview, prompt.replace('\n', ' ')));
    }

    private void renderMessages() {
        messages.removeAllViews();
        updateChatPromptPreview();
        ChatSession session = chatHistory.getCurrentChat();
        if (session == null) {
            return;
        }
        for (ChatMessage message : session.messages) {
            boolean fromUser = "user".equals(message.role);
            addMessage(getString(fromUser ? R.string.role_you : R.string.role_ai),
                    message.content, message.thinking, fromUser);
        }
    }

    private void renderChatHistory() {
        chatHistoryList.removeAllViews();
        ChatSession currentChat = chatHistory.getCurrentChat();
        for (ChatSession session : chatHistory.getSessions()) {
            MaterialButton chatButton = new MaterialButton(this);
            boolean selected = currentChat != null && session.id.equals(currentChat.id);
            chatButton.setText(session.title);
            chatButton.setAllCaps(false);
            chatButton.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            chatButton.setMaxLines(2);
            chatButton.setBackgroundTintList(
                    ColorStateList.valueOf(selected ? 0xFFDCE8FF : 0xFFFFFFFF));
            chatButton.setTextColor(0xFF17213A);
            chatButton.setOnClickListener(view -> switchChat(session.id));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.bottomMargin = dp(8);
            chatHistoryList.addView(chatButton, params);
        }
    }

    private void addToChatHistory(ChatSession session, String role, String content, String thinking) {
        try {
            chatHistory.addMessage(session, role, content, thinking);
        } catch (org.json.JSONException e) {
            reportChatHistorySaveFailure(e);
        }
    }

    private void reportChatHistorySaveFailure(org.json.JSONException error) {
        Log.e("MainActivity", "Could not save chat history", error);
        Toast.makeText(this, R.string.chat_history_save_failed, Toast.LENGTH_LONG).show();
    }

    private void saveSettings() {
        // The default only applies to chats created from now on; existing chats keep their prompt.
        defaultSystemPrompt = systemPromptInput.getText().toString().trim();
        chatHistory.setDefaultSystemPrompt(defaultSystemPrompt);
        getPreferences(MODE_PRIVATE).edit()
                .putString(getString(R.string.system_prompt_preference), defaultSystemPrompt)
                .apply();
        showPage(chatContent);
    }

    private static final class MessageViews {
        final TextView body;
        final TextView thinkingToggle;
        final TextView thinkingBody;

        MessageViews(TextView body, TextView thinkingToggle, TextView thinkingBody) {
            this.body = body;
            this.thinkingToggle = thinkingToggle;
            this.thinkingBody = thinkingBody;
        }
    }

    private MessageViews addMessage(String role, String text, String thinking, boolean fromUser) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(fromUser ? Gravity.END : Gravity.START);
        row.setOrientation(LinearLayout.HORIZONTAL);

        LinearLayout bubble = new LinearLayout(this);
        bubble.setOrientation(LinearLayout.VERTICAL);
        bubble.setPadding(dp(14), dp(10), dp(14), dp(11));
        bubble.setBackground(createBubbleBackground(fromUser ? 0xFFDCE8FF : 0xFFFFFFFF));
        bubble.setElevation(dp(1));

        int maxBubbleWidth = getResources().getDisplayMetrics().widthPixels * 4 / 5 - dp(28);

        TextView roleView = new TextView(this);
        roleView.setText(role);
        roleView.setTextColor(fromUser ? 0xFF31558E : 0xFF57637A);
        roleView.setTextSize(12);
        roleView.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        roleView.setMaxWidth(maxBubbleWidth);
        bubble.addView(roleView);

        TextView thinkingToggle = null;
        TextView thinkingBody = null;
        if (!fromUser) {
            boolean hasThinking = thinking != null && !thinking.trim().isEmpty();
            thinkingToggle = new TextView(this);
            thinkingToggle.setText(R.string.thinking_show);
            thinkingToggle.setTextColor(0xFF4B5E80);
            thinkingToggle.setTextSize(12);
            thinkingToggle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            thinkingToggle.setPadding(0, dp(4), 0, dp(4));
            thinkingToggle.setVisibility(hasThinking ? View.VISIBLE : View.GONE);
            bubble.addView(thinkingToggle);

            thinkingBody = new TextView(this);
            thinkingBody.setText(hasThinking ? thinking.trim() : "");
            thinkingBody.setTextColor(0xFF57637A);
            thinkingBody.setTextSize(13);
            thinkingBody.setLineSpacing(dp(2), 1.0f);
            thinkingBody.setTextIsSelectable(true);
            thinkingBody.setPadding(dp(10), dp(8), dp(10), dp(8));
            thinkingBody.setBackground(createBubbleBackground(0xFFF1F4FA));
            thinkingBody.setMaxWidth(maxBubbleWidth);
            thinkingBody.setVisibility(View.GONE);
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tp.bottomMargin = dp(6);
            bubble.addView(thinkingBody, tp);

            final TextView toggleRef = thinkingToggle;
            final TextView bodyRef = thinkingBody;
            thinkingToggle.setOnClickListener(v -> {
                boolean show = bodyRef.getVisibility() != View.VISIBLE;
                bodyRef.setVisibility(show ? View.VISIBLE : View.GONE);
                toggleRef.setText(show ? R.string.thinking_hide : R.string.thinking_show);
            });
        }

        TextView body = new TextView(this);
        body.setText(text);
        body.setTextColor(0xFF17213A);
        body.setTextSize(16);
        body.setLineSpacing(dp(2), 1.0f);
        body.setTextIsSelectable(true);
        body.setMaxWidth(maxBubbleWidth);
        bubble.addView(body);

        row.addView(bubble, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowParams.bottomMargin = dp(12);
        messages.addView(row, rowParams);
        scrollToLatest();
        return new MessageViews(body, thinkingToggle, thinkingBody);
    }

    private GradientDrawable createBubbleBackground(int color) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(18));
        return background;
    }

    private void updateControls() {
        sendButton.setEnabled(ai != null && !busy);
        newChatButton.setEnabled(!busy);
        editChatPromptButton.setEnabled(!busy);
        saveSettingsButton.setEnabled(!busy);
        refreshButton.setEnabled(!busy && !connectionAttemptInProgress);
        historyTab.setEnabled(!busy);
        sendButton.setVisibility(streaming ? View.GONE : View.VISIBLE);
        stopButton.setVisibility(streaming ? View.VISIBLE : View.GONE);
    }

    private void finishRequest() {
        busy = false;
        streaming = false;
        updateControls();
    }

    private void scrollToLatest() {
        chatScroll.post(() -> chatScroll.scrollTo(0, chatScroll.getChildAt(0).getHeight()));
    }

    private boolean isNearBottom() {
        View content = chatScroll.getChildAt(0);
        if (content == null) {
            return true;
        }
        int remaining = content.getHeight() - chatScroll.getScrollY() - chatScroll.getHeight();
        return remaining <= dp(48);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        Ollama4School client = ai;
        if (client != null) {
            client.cancel();
        }
        io.shutdownNow();
        super.onDestroy();
    }
}
