package com.pmg.englishvocabulary;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.URL;
import javax.net.ssl.HttpsURLConnection;

final class OpenAIConnection {
    static boolean validModel(String model) {
        return model.matches("[a-zA-Z0-9][a-zA-Z0-9.:_-]{0,255}");
    }

    static String test(String model, String token) {
        if (!validModel(model)) return "Invalid model ID.";
        HttpsURLConnection connection = null;
        try {
            URL url = new URL("https://api.openai.com/v1/models/" + model);
            connection = (HttpsURLConnection) url.openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setUseCaches(false);
            connection.setConnectTimeout(10000);
            connection.setReadTimeout(15000);
            connection.setRequestProperty("Authorization", "Bearer " + token);
            return result(connection.getResponseCode(), model);
        } catch (SocketTimeoutException e) {
            return "The connection timed out. Try again.";
        } catch (IOException e) {
            return "Could not reach OpenAI. Check your internet connection.";
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    static String result(int code, String model) {
        switch (code) {
            case 200: return "Connected to OpenAI. Available model: " + model;
            case 401: return "OpenAI rejected the API key. Check it or enter a new one.";
            case 403: return "Access denied. Check the key’s permission to read models.";
            case 404: return "This model does not exist or is unavailable for this key.";
            case 429: return "Limit reached. Check your account limits or try again later.";
            default: return "Connection test failed (HTTP " + code + ").";
        }
    }
}
