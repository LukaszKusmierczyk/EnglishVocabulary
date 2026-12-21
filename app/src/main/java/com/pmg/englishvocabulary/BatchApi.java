package com.pmg.englishvocabulary;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import javax.net.ssl.HttpsURLConnection;

final class BatchApi {
    static final class HttpError extends IOException {
        final int code;
        HttpError(int code) { this.code = code; }
    }

    private final String key;

    BatchApi(String key) { this.key = key; }

    String upload(StringBuilder jsonl) throws IOException, JSONException {
        String boundary = UUID.randomUUID().toString();
        String form = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"purpose\"\r\n\r\nbatch\r\n"
                + "--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"lessons.jsonl\"\r\n"
                + "Content-Type: application/jsonl\r\n\r\n" + jsonl + "\r\n--" + boundary + "--\r\n";
        return request("files", "multipart/form-data; boundary=" + boundary, form, null).getString("id");
    }

    JSONObject respond(JSONObject body) throws IOException, JSONException {
        return request("responses", "application/json", body.toString(), null);
    }

    JSONObject create(String file) throws IOException, JSONException {
        JSONObject data = new JSONObject().put("input_file_id", file)
                .put("endpoint", BatchPayload.ENDPOINT).put("completion_window", "24h");
        return request("batches", "application/json", data.toString(), null);
    }

    JSONObject status(String id) throws IOException, JSONException {
        return request("batches/" + safe(id), null, null, null);
    }

    // Recover a lost POST response without automatically submitting another paid batch.
    JSONObject find(String file) throws IOException, JSONException {
        String after = "";
        while (true) {
            JSONObject page = request("batches?limit=100" + after, null, null, null);
            JSONArray data = page.getJSONArray("data");
            for (int i = 0; i < data.length(); i++) {
                JSONObject batch = data.getJSONObject(i);
                if (file.equals(batch.optString("input_file_id"))) return batch;
            }
            if (!page.optBoolean("has_more") || data.length() == 0) return null;
            after = "&after=" + safe(page.getString("last_id"));
        }
    }

    void download(String file, BatchPayload.Results results) throws IOException, JSONException {
        request("files/" + safe(file) + "/content", null, null, results);
    }

    private String safe(String id) throws IOException {
        if (!id.matches("[A-Za-z0-9_-]+")) throw new IOException();
        return id;
    }

    private JSONObject request(String path, String type, String payload, BatchPayload.Results results)
            throws IOException, JSONException {
        HttpsURLConnection http = (HttpsURLConnection) new URL("https://api.openai.com/v1/" + path).openConnection();
        try {
            http.setInstanceFollowRedirects(false);
            http.setUseCaches(false);
            http.setConnectTimeout(15000);
            http.setReadTimeout("responses".equals(path) ? 180000 : 60000);
            http.setRequestProperty("Authorization", "Bearer " + key);
            if (payload != null) {
                byte[] bytes = payload.getBytes(StandardCharsets.UTF_8);
                http.setRequestMethod("POST");
                http.setDoOutput(true);
                http.setFixedLengthStreamingMode(bytes.length);
                http.setRequestProperty("Content-Type", type);
                try (OutputStream stream = http.getOutputStream()) { stream.write(bytes); }
            }
            int code = http.getResponseCode();
            if (code < 200 || code >= 300) throw new HttpError(code);
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                    http.getInputStream(), StandardCharsets.UTF_8))) {
                StringBuilder json = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    if (results == null) json.append(line);
                    else results.accept(line);
                }
                return results == null ? new JSONObject(json.toString()) : null;
            }
        } finally {
            http.disconnect();
        }
    }
}
