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
        if (!validModel(model)) return "Nieprawidłowy identyfikator modelu.";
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
            return "Upłynął czas oczekiwania. Spróbuj ponownie.";
        } catch (IOException e) {
            return "Nie udało się połączyć z OpenAI. Sprawdź połączenie z internetem.";
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    static String result(int code, String model) {
        switch (code) {
            case 200: return "Połączono z OpenAI. Dostępny model: " + model;
            case 401: return "OpenAI odrzuciło klucz API. Sprawdź go lub podaj nowy.";
            case 403: return "Brak dostępu. Sprawdź uprawnienia klucza do odczytu modeli.";
            case 404: return "Model nie istnieje lub jest niedostępny dla tego klucza.";
            case 429: return "Przekroczono limit. Sprawdź limity konta lub spróbuj później.";
            default: return "Test nie powiódł się (HTTP " + code + ").";
        }
    }
}
