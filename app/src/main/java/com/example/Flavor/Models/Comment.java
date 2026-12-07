package com.example.Flavor.Models;

import java.io.Serializable;
import java.util.HashMap;
import java.util.Map;

/**
 * Represents a user comment attached to a recipe under Comments/{recipeId}/{commentId}.
 */
public class Comment implements Serializable {

    private String id;
    private String recipeId;
    private String userId;
    private String userNickname;
    private String userPhotoUrl;
    private String text;
    private long timestamp;

    public Comment() {
    }

    public Comment(String id, String recipeId, String userId, String userNickname,
                   String userPhotoUrl, String text, long timestamp) {
        this.id = id;
        this.recipeId = recipeId;
        this.userId = userId;
        this.userNickname = userNickname;
        this.userPhotoUrl = userPhotoUrl;
        this.text = text;
        this.timestamp = timestamp;
    }

    public Comment(Map<String, Object> map) {
        if (map == null) return;
        this.id = asString(map.get("id"));
        this.recipeId = asString(map.get("recipeId"));
        this.userId = asString(map.get("userId"));
        this.userNickname = asString(map.get("userNickname"));
        this.userPhotoUrl = asString(map.get("userPhotoUrl"));
        this.text = asString(map.get("text"));
        Object ts = map.get("timestamp");
        this.timestamp = (ts instanceof Number) ? ((Number) ts).longValue() : System.currentTimeMillis();
    }

    private static String asString(Object obj) {
        return obj != null ? String.valueOf(obj) : "";
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getRecipeId() { return recipeId; }
    public void setRecipeId(String recipeId) { this.recipeId = recipeId; }

    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }

    public String getUserNickname() { return userNickname; }
    public void setUserNickname(String userNickname) { this.userNickname = userNickname; }

    public String getUserPhotoUrl() { return userPhotoUrl; }
    public void setUserPhotoUrl(String userPhotoUrl) { this.userPhotoUrl = userPhotoUrl; }

    public String getText() { return text; }
    public void setText(String text) { this.text = text; }

    public long getTimestamp() { return timestamp; }
    public void setTimestamp(long timestamp) { this.timestamp = timestamp; }

    public Map<String, Object> toMap() {
        Map<String, Object> map = new HashMap<>();
        map.put("id", id);
        map.put("recipeId", recipeId);
        map.put("userId", userId);
        map.put("userNickname", userNickname);
        map.put("userPhotoUrl", userPhotoUrl);
        map.put("text", text);
        map.put("timestamp", timestamp);
        return map;
    }
}
