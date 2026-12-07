package com.example.Flavor;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;

import com.example.Flavor.Models.Recipe;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Multi-provider AI Chef HTTP client supporting keyless Pollinations AI, Gemini, Groq, and OpenAI/custom endpoints.
 */
public final class AiRecipeService {

    public static final int FREE_RATE_LIMIT_SECONDS = 45;

    private static final String POLLINATIONS_URL = "https://text.pollinations.ai/openai";
    private static final String GROQ_URL = "https://api.groq.com/openai/v1/chat/completions";
    private static final String GEMINI_URL_TEMPLATE =
            "https://generativelanguage.googleapis.com/v1beta/models/%s:generateContent?key=%s";

    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool();

    private static final class RateLimitException extends IOException {
        final int waitSeconds;

        RateLimitException(int waitSeconds) {
            super("HTTP 429 rate limit (" + waitSeconds + "s)");
            this.waitSeconds = waitSeconds;
        }
    }

    private static void postMain(Runnable runnable) {
        new Handler(Looper.getMainLooper()).post(runnable);
    }

    public static class AiCollectionResult {
        public final String collectionTitle;
        public final String collectionSubtitle;
        public final String chefTip;
        public final List<String> matchedCommunityIds;
        public final List<Recipe> generatedRecipes;

        public AiCollectionResult(String collectionTitle, String collectionSubtitle, String chefTip,
                                  List<String> matchedCommunityIds, List<Recipe> generatedRecipes) {
            this.collectionTitle = collectionTitle;
            this.collectionSubtitle = collectionSubtitle;
            this.chefTip = chefTip;
            this.matchedCommunityIds = matchedCommunityIds;
            this.generatedRecipes = generatedRecipes;
        }
    }

    public interface Callback<T> {
        void onSuccess(T result);
        void onError(String message);
        default void onRateLimited(int remainingSeconds) {
            onError("Rate limited: wait " + remainingSeconds + "s");
        }
    }

    private AiRecipeService() {}

    public static String buildCacheKey(Context context, String themeOrPrompt) {
        String provider = AppPreferences.getAiProvider(context.getApplicationContext());
        String lang = Locale.getDefault().getLanguage();
        String normalizedPrompt = themeOrPrompt == null ? "" : themeOrPrompt.trim().toLowerCase(Locale.ROOT);
        return lang + "::" + provider + "::" + normalizedPrompt;
    }

    public static boolean hasCachedCollection(Context context, String themeOrPrompt) {
        String cached = AppPreferences.getCachedAiCollection(
                context.getApplicationContext(), buildCacheKey(context, themeOrPrompt));
        return !TextUtils.isEmpty(cached);
    }

    public static int getRemainingCooldownSeconds(Context context) {
        Context appCtx = context.getApplicationContext();
        if (!AppPreferences.PROVIDER_FREE.equals(AppPreferences.getAiProvider(appCtx))) {
            return 0;
        }
        long diffMs = AppPreferences.getFreeAiCooldownUntilMs(appCtx) - System.currentTimeMillis();
        if (diffMs <= 0L) return 0;
        return (int) Math.min(FREE_RATE_LIMIT_SECONDS, Math.ceil(diffMs / 1000.0));
    }

    private static void markFreeCooldown(Context appCtx, int seconds) {
        AppPreferences.setFreeAiCooldownUntilMs(
                appCtx, System.currentTimeMillis() + Math.max(1, seconds) * 1000L);
    }

    public static void curateCollection(Context context,
                                        String themeOrPrompt,
                                        List<Recipe> communityCatalog,
                                        boolean forceRefresh,
                                        Callback<AiCollectionResult> callback) {
        Context appCtx = context.getApplicationContext();
        String provider = AppPreferences.getAiProvider(appCtx);
        String apiKey = AppPreferences.getAiApiKey(appCtx);
        String model = AppPreferences.getAiModel(appCtx);
        String customUrl = AppPreferences.getAiCustomUrl(appCtx);

        String lang = Locale.getDefault().getLanguage();
        String cacheKey = buildCacheKey(appCtx, themeOrPrompt);

        if (!forceRefresh) {
            String cached = AppPreferences.getCachedAiCollection(appCtx, cacheKey);
            if (!TextUtils.isEmpty(cached)) {
                try {
                    AiCollectionResult parsed = parseCollectionJson(cached, themeOrPrompt);
                    if (!parsed.generatedRecipes.isEmpty()) {
                        postMain(() -> callback.onSuccess(parsed));
                        return;
                    }
                } catch (Exception ignored) {
                    // Cache invalid, fall through to fresh request
                }
            }
        }

        if (!AppPreferences.PROVIDER_FREE.equals(provider) && TextUtils.isEmpty(apiKey)) {
            String err = appCtx.getString(R.string.ai_missing_key, provider);
            postMain(() -> callback.onError(err));
            return;
        }

        int cooldown = getRemainingCooldownSeconds(appCtx);
        if (cooldown > 0) {
            postMain(() -> callback.onRateLimited(cooldown));
            return;
        }

        String systemPrompt = buildSystemPrompt(lang);
        String userPrompt = buildUserPrompt(themeOrPrompt, communityCatalog);

        EXECUTOR.execute(() -> {
            try {
                String assistantContent = executeProviderRequest(
                        provider, apiKey, model, customUrl, systemPrompt, userPrompt);
                String jsonOnly = extractJsonObjectString(assistantContent);
                AiCollectionResult result = parseCollectionJson(jsonOnly, themeOrPrompt);
                if (result.generatedRecipes.isEmpty() && result.matchedCommunityIds.isEmpty()) {
                    throw new IOException("AI returned an empty collection");
                }
                if (AppPreferences.PROVIDER_FREE.equals(provider)) {
                    markFreeCooldown(appCtx, FREE_RATE_LIMIT_SECONDS);
                }
                AppPreferences.saveCachedAiCollection(appCtx, cacheKey, jsonOnly);
                postMain(() -> callback.onSuccess(result));
            } catch (RateLimitException rle) {
                markFreeCooldown(appCtx, rle.waitSeconds);
                postMain(() -> callback.onRateLimited(rle.waitSeconds));
            } catch (Exception e) {
                String msg = e.getMessage() != null ? e.getMessage() : "Unknown network error";
                postMain(() -> callback.onError(msg));
            }
        });
    }

    public static void testConnection(Context context,
                                      String provider,
                                      String apiKey,
                                      String model,
                                      String customUrl,
                                      Callback<String> callback) {
        Context appCtx = context.getApplicationContext();
        if (!AppPreferences.PROVIDER_FREE.equals(provider) && TextUtils.isEmpty(apiKey)) {
            postMain(() -> callback.onError(appCtx.getString(R.string.ai_missing_key, provider)));
            return;
        }
        if (AppPreferences.PROVIDER_FREE.equals(provider)) {
            int cooldown = getRemainingCooldownSeconds(appCtx);
            if (cooldown > 0) {
                postMain(() -> callback.onRateLimited(cooldown));
                return;
            }
        }
        EXECUTOR.execute(() -> {
            try {
                String effectiveModel = TextUtils.isEmpty(model)
                        ? AppPreferences.getDefaultModelForProvider(provider) : model;
                String reply = executeProviderRequest(
                        provider,
                        apiKey,
                        effectiveModel,
                        customUrl,
                        "You are a helpful culinary assistant. Reply concisely in JSON.",
                        "Reply with valid JSON only: {\"status\":\"ok\",\"chef\":\"ready\"}"
                );
                String extracted = extractJsonObjectString(reply);
                new JSONObject(extracted);
                if (AppPreferences.PROVIDER_FREE.equals(provider)) {
                    markFreeCooldown(appCtx, FREE_RATE_LIMIT_SECONDS);
                }
                postMain(() -> callback.onSuccess(provider + " (" + effectiveModel + ")"));
            } catch (RateLimitException rle) {
                markFreeCooldown(appCtx, rle.waitSeconds);
                postMain(() -> callback.onRateLimited(rle.waitSeconds));
            } catch (Exception e) {
                String msg = e.getMessage() != null ? e.getMessage() : "Connection failed";
                postMain(() -> callback.onError(msg));
            }
        });
    }

    private static String buildSystemPrompt(String lang) {
        String langRule = "ru".equalsIgnoreCase(lang)
                ? "Write all human-readable fields (collectionTitle, collectionSubtitle, chefTip, title, description, ingredients, instructions) in natural Russian."
                : "Write all human-readable fields (collectionTitle, collectionSubtitle, chefTip, title, description, ingredients, instructions) in natural English.";

        return "You are Flavor AI Chef, a creative culinary curator. "
                + langRule + " "
                + "Return ONLY one valid JSON object with no markdown fences and no extra text. "
                + "Schema: {\"collectionTitle\":string,\"collectionSubtitle\":string,\"chefTip\":string,"
                + "\"matchedCommunityIds\":[string],\"recipes\":[{\"title\":string,\"description\":string,"
                + "\"category\":\"breakfast\"|\"lunch\"|\"dinner\"|\"snack\"|\"dessert\"|\"drinks\","
                + "\"cookingTimeMinutes\":number,\"difficulty\":\"easy\"|\"medium\"|\"hard\","
                + "\"ingredients\":string,\"instructions\":string}]}. "
                + "Generate 4 diverse, practical, delicious recipes in \"recipes\". "
                + "Separate each item in \"ingredients\" with \\n and each numbered step in \"instructions\" with \\n.";
    }

    private static String buildUserPrompt(String themeOrPrompt, List<Recipe> communityCatalog) {
        StringBuilder sb = new StringBuilder();
        sb.append("Create a curated recipe collection for: \"").append(themeOrPrompt).append("\".\n");
        if (communityCatalog != null && !communityCatalog.isEmpty()) {
            sb.append("Optional community recipes you may also include by ID in matchedCommunityIds if genuinely relevant:\n");
            int limit = Math.min(15, communityCatalog.size());
            for (int i = 0; i < limit; i++) {
                Recipe r = communityCatalog.get(i);
                if (r.getId() != null && r.getTitle() != null) {
                    sb.append("- ").append(r.getId())
                            .append(" | ").append(r.getTitle())
                            .append(" (").append(r.getCategoryId()).append(")\n");
                }
            }
        }
        return sb.toString();
    }

    private static String executeProviderRequest(String provider,
                                                 String apiKey,
                                                 String model,
                                                 String customUrl,
                                                 String systemPrompt,
                                                 String userPrompt) throws IOException, JSONException {
        if (AppPreferences.PROVIDER_GEMINI.equals(provider)) {
            return callGemini(apiKey, model, systemPrompt, userPrompt);
        }
        String endpointUrl;
        String effectiveKey = apiKey;
        if (AppPreferences.PROVIDER_GROQ.equals(provider)) {
            endpointUrl = GROQ_URL;
        } else if (AppPreferences.PROVIDER_OPENAI.equals(provider)) {
            endpointUrl = TextUtils.isEmpty(customUrl) ? AppPreferences.DEFAULT_OPENAI_URL : customUrl;
        } else {
            endpointUrl = POLLINATIONS_URL;
            effectiveKey = null;
        }
        return callOpenAiCompatible(endpointUrl, effectiveKey, model, systemPrompt, userPrompt);
    }

    private static String callOpenAiCompatible(String endpointUrl,
                                               String apiKey,
                                               String model,
                                               String systemPrompt,
                                               String userPrompt) throws IOException, JSONException {
        JSONObject body = new JSONObject();
        body.put("model", model);
        JSONArray messages = new JSONArray();
        messages.put(new JSONObject().put("role", "system").put("content", systemPrompt));
        messages.put(new JSONObject().put("role", "user").put("content", userPrompt));
        body.put("messages", messages);
        body.put("temperature", 0.7);

        HttpURLConnection conn = (HttpURLConnection) new URL(endpointUrl).openConnection();
        try {
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(20000);
            conn.setReadTimeout(40000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            if (apiKey != null && !apiKey.isEmpty()) {
                conn.setRequestProperty("Authorization", "Bearer " + apiKey);
            }

            try (OutputStream os = conn.getOutputStream()) {
                os.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }

            String responseText = readResponseOrThrow(conn);
            JSONObject root = new JSONObject(responseText);
            return root.getJSONArray("choices")
                    .getJSONObject(0)
                    .getJSONObject("message")
                    .getString("content");
        } finally {
            conn.disconnect();
        }
    }

    private static String callGemini(String apiKey,
                                     String model,
                                     String systemPrompt,
                                     String userPrompt) throws IOException, JSONException {
        String urlStr = String.format(Locale.ROOT, GEMINI_URL_TEMPLATE, model, apiKey);

        JSONObject body = new JSONObject();
        JSONObject sysPart = new JSONObject().put("text", systemPrompt);
        body.put("systemInstruction", new JSONObject().put("parts", new JSONArray().put(sysPart)));

        JSONObject userPart = new JSONObject().put("text", userPrompt);
        JSONObject content = new JSONObject()
                .put("role", "user")
                .put("parts", new JSONArray().put(userPart));
        body.put("contents", new JSONArray().put(content));

        JSONObject genConfig = new JSONObject()
                .put("temperature", 0.7)
                .put("responseMimeType", "application/json");
        body.put("generationConfig", genConfig);

        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        try {
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(20000);
            conn.setReadTimeout(40000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");

            try (OutputStream os = conn.getOutputStream()) {
                os.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }

            String responseText = readResponseOrThrow(conn);
            JSONObject root = new JSONObject(responseText);
            return root.getJSONArray("candidates")
                    .getJSONObject(0)
                    .getJSONObject("content")
                    .getJSONArray("parts")
                    .getJSONObject(0)
                    .getString("text");
        } finally {
            conn.disconnect();
        }
    }

    private static String readResponseOrThrow(HttpURLConnection conn) throws IOException {
        int code = conn.getResponseCode();
        InputStream stream = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
        StringBuilder sb = new StringBuilder();
        if (stream != null) {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line).append('\n');
                }
            }
        }
        String text = sb.toString().trim();
        if (code < 200 || code >= 300) {
            if (isRateLimitHttpError(code, text)) {
                throw new RateLimitException(FREE_RATE_LIMIT_SECONDS);
            }
            throw new IOException("HTTP " + code + (text.isEmpty() ? "" : ": " + extractApiErrorMessage(text)));
        }
        return text;
    }

    public static boolean isRateLimitHttpError(int httpCode, String responseBody) {
        if (httpCode == 429) return true;
        if (responseBody == null) return false;
        String lower = responseBody.toLowerCase(Locale.ROOT);
        return lower.contains("rate limit")
                || lower.contains("too many requests")
                || lower.contains("cooldown")
                || lower.contains("429");
    }

    private static String extractApiErrorMessage(String raw) {
        try {
            JSONObject obj = new JSONObject(raw);
            if (obj.has("error")) {
                Object err = obj.get("error");
                if (err instanceof JSONObject) {
                    return ((JSONObject) err).optString("message", raw);
                }
                return String.valueOf(err);
            }
        } catch (Exception ignored) {}
        return raw.length() > 180 ? raw.substring(0, 180) + "…" : raw;
    }

    public static String extractJsonObjectString(String raw) throws JSONException {
        if (raw == null) throw new JSONException("Empty AI response");
        int firstBrace = raw.indexOf('{');
        int lastBrace = raw.lastIndexOf('}');
        if (firstBrace < 0 || lastBrace <= firstBrace) {
            throw new JSONException("No JSON object found in AI response");
        }
        return raw.substring(firstBrace, lastBrace + 1);
    }

    public static AiCollectionResult parseCollectionJson(String jsonString, String seedKey) throws JSONException {
        String cleanJson = extractJsonObjectString(jsonString);
        JSONObject root = new JSONObject(cleanJson);

        String title = root.optString("collectionTitle", seedKey);
        String subtitle = root.optString("collectionSubtitle", "");
        String chefTip = root.optString("chefTip", "");

        List<String> matchedIds = new ArrayList<>();
        JSONArray matchedArr = root.optJSONArray("matchedCommunityIds");
        if (matchedArr != null) {
            for (int i = 0; i < matchedArr.length(); i++) {
                String id = matchedArr.optString(i, "").trim();
                if (!id.isEmpty()) matchedIds.add(id);
            }
        }

        List<Recipe> recipes = new ArrayList<>();
        JSONArray recipesArr = root.optJSONArray("recipes");
        if (recipesArr != null) {
            long baseTs = System.currentTimeMillis();
            for (int i = 0; i < recipesArr.length(); i++) {
                JSONObject item = recipesArr.optJSONObject(i);
                if (item == null) continue;
                String rTitle = item.optString("title", "").trim();
                String rDesc = item.optString("description", "").trim();
                String rCat = item.optString("category", CategoryHelper.CAT_OTHER);
                int rTime = item.optInt("cookingTimeMinutes", 0);
                String rDiff = item.optString("difficulty", "easy");
                String rIng = parseFlexibleTextField(item.opt("ingredients"));
                String rInst = parseFlexibleTextField(item.opt("instructions"));

                if (rTitle.isEmpty()) continue;

                Recipe recipe = new Recipe(rTitle, rDesc, rIng, rInst, rCat, "", "");
                String deterministicId = "ai_" + Math.abs((rTitle + "::" + seedKey).hashCode());
                recipe.setId(deterministicId);
                recipe.setCookingTimeMinutes(rTime);
                recipe.setDifficulty(rDiff);
                recipe.setAiGenerated(true);
                recipe.setTimestamp(baseTs - (i * 1000L));
                recipes.add(recipe);
            }
        }

        return new AiCollectionResult(title, subtitle, chefTip, matchedIds, recipes);
    }

    private static String parseFlexibleTextField(Object field) {
        if (field instanceof JSONArray) {
            JSONArray arr = (JSONArray) field;
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < arr.length(); i++) {
                String item = arr.optString(i, "").trim();
                if (!item.isEmpty()) {
                    if (sb.length() > 0) sb.append('\n');
                    sb.append(item);
                }
            }
            return sb.toString();
        }
        return field != null ? String.valueOf(field).trim() : "";
    }
}
