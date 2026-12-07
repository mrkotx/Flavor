package com.example.Flavor.Models;

import java.io.Serializable;
import java.util.HashMap;
import java.util.Map;

/**
 * Represents a user-created saved recipe folder stored under UserFolders/{userId}/{folderId}.
 */
public class RecipeFolder implements Serializable {

    private String id;
    private String name;
    private String emoji;
    private long createdAt;
    private Map<String, Boolean> recipeIds = new HashMap<>();

    public RecipeFolder() {
    }

    public RecipeFolder(String id, String name, String emoji) {
        this.id = id;
        this.name = name;
        this.emoji = emoji != null ? emoji : "📁";
        this.createdAt = System.currentTimeMillis();
        this.recipeIds = new HashMap<>();
    }

    @SuppressWarnings("unchecked")
    public RecipeFolder(Map<String, Object> map) {
        if (map == null) return;
        this.id = asString(map.get("id"));
        this.name = asString(map.get("name"));
        String em = asString(map.get("emoji"));
        this.emoji = em.isEmpty() ? "📁" : em;
        Object ts = map.get("createdAt");
        this.createdAt = (ts instanceof Number) ? ((Number) ts).longValue() : System.currentTimeMillis();

        this.recipeIds = new HashMap<>();
        Object idsObj = map.get("recipeIds");
        if (idsObj instanceof Map<?, ?>) {
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) idsObj).entrySet()) {
                if (entry.getKey() != null && Boolean.TRUE.equals(entry.getValue())) {
                    this.recipeIds.put(String.valueOf(entry.getKey()), true);
                }
            }
        }
    }

    private static String asString(Object obj) {
        return obj != null ? String.valueOf(obj) : "";
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getEmoji() { return emoji == null || emoji.isEmpty() ? "📁" : emoji; }
    public void setEmoji(String emoji) { this.emoji = emoji; }

    public long getCreatedAt() { return createdAt; }
    public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }

    public Map<String, Boolean> getRecipeIds() {
        if (recipeIds == null) recipeIds = new HashMap<>();
        return recipeIds;
    }

    public void setRecipeIds(Map<String, Boolean> recipeIds) {
        this.recipeIds = recipeIds != null ? recipeIds : new HashMap<>();
    }

    public int getRecipeCount() {
        return getRecipeIds().size();
    }

    public boolean containsRecipe(String recipeId) {
        return recipeId != null && Boolean.TRUE.equals(getRecipeIds().get(recipeId));
    }

    public Map<String, Object> toMap() {
        Map<String, Object> map = new HashMap<>();
        map.put("id", id);
        map.put("name", name);
        map.put("emoji", getEmoji());
        map.put("createdAt", createdAt);
        map.put("recipeIds", getRecipeIds());
        return map;
    }
}
