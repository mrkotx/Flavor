package com.example.Flavor;

import com.example.Flavor.Models.Comment;
import com.example.Flavor.Models.Recipe;
import com.example.Flavor.Models.RecipeFolder;

import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * Unit tests for category normalization, model deserialization, and AI JSON parsing.
 */
public class ExampleUnitTest {

    @Test
    public void categoryHelper_normalizesRussianAndEnglishCategories() {
        assertEquals(CategoryHelper.CAT_ALL, CategoryHelper.normalize("Все"));
        assertEquals(CategoryHelper.CAT_ALL, CategoryHelper.normalize("all"));
        assertEquals(CategoryHelper.CAT_BREAKFAST, CategoryHelper.normalize("Завтрак"));
        assertEquals(CategoryHelper.CAT_BREAKFAST, CategoryHelper.normalize("Breakfast"));
        assertEquals(CategoryHelper.CAT_LUNCH, CategoryHelper.normalize("Обед"));
        assertEquals(CategoryHelper.CAT_DINNER, CategoryHelper.normalize("Ужин"));
        assertEquals(CategoryHelper.CAT_SNACK, CategoryHelper.normalize("Перекус"));
        assertEquals(CategoryHelper.CAT_DESSERT, CategoryHelper.normalize("Desserts"));
        assertEquals(CategoryHelper.CAT_DRINKS, CategoryHelper.normalize("Drinks"));
        assertEquals(CategoryHelper.CAT_OTHER, CategoryHelper.normalize("unknown_cat"));
        assertEquals(CategoryHelper.CAT_OTHER, CategoryHelper.normalize(null));
    }

    @Test
    public void categoryHelper_normalizesDifficulty() {
        assertEquals("easy", CategoryHelper.normalizeDifficulty("Easy"));
        assertEquals("easy", CategoryHelper.normalizeDifficulty("легко"));
        assertEquals("medium", CategoryHelper.normalizeDifficulty("средне"));
        assertEquals("hard", CategoryHelper.normalizeDifficulty("HARD"));
        assertEquals("", CategoryHelper.normalizeDifficulty(null));
    }

    @Test
    public void recipe_safeMapDeserializationAndIngredientsCount() {
        Map<String, Object> map = new HashMap<>();
        map.put("id", "r_1");
        map.put("title", "Omelette");
        map.put("description", "Fluffy breakfast");
        map.put("ingredients", "2 eggs\n50ml milk\nSalt");
        map.put("instructions", "Whisk and cook");
        map.put("categoryId", "Завтрак");
        map.put("timestamp", 1700000000000L);
        map.put("cookingTimeMinutes", 10L);
        map.put("difficulty", "Easy");
        map.put("likesCount", 5);
        map.put("commentsCount", 2L);
        map.put("isAiGenerated", false);

        Recipe recipe = new Recipe(map);
        assertEquals("r_1", recipe.getId());
        assertEquals("Omelette", recipe.getTitle());
        assertEquals(CategoryHelper.CAT_BREAKFAST, recipe.getCategoryId());
        assertEquals(10, recipe.getCookingTimeMinutes());
        assertEquals("easy", recipe.getDifficulty());
        assertEquals(5, recipe.getLikesCount());
        assertEquals(2, recipe.getCommentsCount());
        assertFalse(recipe.isAiGenerated());
        assertEquals(3, recipe.getIngredientsCount());

        recipe.setIngredients("tomato, cucumber, olive oil, feta");
        assertEquals(4, recipe.getIngredientsCount());
    }

    @Test
    public void commentAndFolder_safeMapDeserialization() {
        Map<String, Object> cMap = new HashMap<>();
        cMap.put("id", "c1");
        cMap.put("recipeId", "r1");
        cMap.put("userId", "u1");
        cMap.put("userNickname", "Alex");
        cMap.put("text", "Delicious!");
        cMap.put("timestamp", 1700000000000L);

        Comment comment = new Comment(cMap);
        assertEquals("c1", comment.getId());
        assertEquals("Alex", comment.getUserNickname());
        assertEquals("Delicious!", comment.getText());

        Map<String, Object> ids = new HashMap<>();
        ids.put("r1", true);
        ids.put("r2", true);
        Map<String, Object> fMap = new HashMap<>();
        fMap.put("id", "f1");
        fMap.put("name", "Quick Dinners");
        fMap.put("emoji", "⚡");
        fMap.put("recipeIds", ids);

        RecipeFolder folder = new RecipeFolder(fMap);
        assertEquals("Quick Dinners", folder.getName());
        assertEquals("⚡", folder.getEmoji());
        assertEquals(2, folder.getRecipeCount());
        assertTrue(folder.containsRecipe("r1"));
        assertFalse(folder.containsRecipe("r3"));
    }

    @Test
    public void aiService_parsesMarkdownFencedAndPlainJsonIntoRecipes() throws Exception {
        String fenced = "Here is your curated menu:\n```json\n"
                + "{\n"
                + "  \"collectionTitle\": \"Quick 15-Min Bites\",\n"
                + "  \"collectionSubtitle\": \"Fast and delicious\",\n"
                + "  \"chefTip\": \"Prep your pan first!\",\n"
                + "  \"matchedCommunityIds\": [\"rec_10\"],\n"
                + "  \"recipes\": [\n"
                + "    {\n"
                + "      \"title\": \"Garlic Shrimp Pasta\",\n"
                + "      \"description\": \"12-minute weeknight dinner\",\n"
                + "      \"category\": \"dinner\",\n"
                + "      \"cookingTimeMinutes\": 12,\n"
                + "      \"difficulty\": \"easy\",\n"
                + "      \"ingredients\": \"200g spaghetti\\n150g shrimp\\n2 cloves garlic\",\n"
                + "      \"instructions\": \"1. Boil pasta\\n2. Sear shrimp with garlic\"\n"
                + "    }\n"
                + "  ]\n"
                + "}\n"
                + "```\nEnjoy cooking!";

        AiRecipeService.AiCollectionResult result = AiRecipeService.parseCollectionJson(fenced, "quick");
        assertEquals("Quick 15-Min Bites", result.collectionTitle);
        assertEquals("Fast and delicious", result.collectionSubtitle);
        assertEquals("Prep your pan first!", result.chefTip);
        assertEquals(1, result.matchedCommunityIds.size());
        assertEquals("rec_10", result.matchedCommunityIds.get(0));
        assertEquals(1, result.generatedRecipes.size());

        Recipe r = result.generatedRecipes.get(0);
        assertNotNull(r.getId());
        assertTrue(r.getId().startsWith("ai_"));
        assertEquals("Garlic Shrimp Pasta", r.getTitle());
        assertEquals(CategoryHelper.CAT_DINNER, r.getCategoryId());
        assertEquals(12, r.getCookingTimeMinutes());
        assertEquals("easy", r.getDifficulty());
        assertEquals(3, r.getIngredientsCount());
        assertTrue(r.isAiGenerated());

        String plain = "{\"collectionTitle\":\"Healthy\",\"recipes\":[{\"title\":\"Avocado Toast\",\"category\":\"breakfast\",\"ingredients\":[\"2 slices bread\",\"1 avocado\"],\"instructions\":[\"Toast bread\",\"Mash avocado\"]}]}";
        AiRecipeService.AiCollectionResult plainResult = AiRecipeService.parseCollectionJson(plain, "healthy");
        assertEquals("Healthy", plainResult.collectionTitle);
        assertEquals(1, plainResult.generatedRecipes.size());
        assertEquals(CategoryHelper.CAT_BREAKFAST, plainResult.generatedRecipes.get(0).getCategoryId());
        assertEquals(2, plainResult.generatedRecipes.get(0).getIngredientsCount());
    }

    @Test
    public void aiService_detectsRateLimitHttpErrors() {
        assertTrue(AiRecipeService.isRateLimitHttpError(429, ""));
        assertTrue(AiRecipeService.isRateLimitHttpError(500, "Rate limit reached: wait 45s"));
        assertTrue(AiRecipeService.isRateLimitHttpError(403, "Too Many Requests"));
        assertFalse(AiRecipeService.isRateLimitHttpError(500, "Internal server error"));
        assertFalse(AiRecipeService.isRateLimitHttpError(401, "Invalid API key"));
    }
}
