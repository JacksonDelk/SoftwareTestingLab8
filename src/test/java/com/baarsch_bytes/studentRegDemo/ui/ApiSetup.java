package com.baarsch_bytes.studentRegDemo.ui;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Creates test data through the REST API, so UI tests only drive the screens they are testing.
 * Setting up through the UI would be slower and would make a test fail for the wrong reason.
 */
public final class ApiSetup {

    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final Pattern ID = Pattern.compile("\"id\"\\s*:\\s*(\\d+)");

    private final String baseUrl;

    public ApiSetup(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public long createStudent(String name, String major, double gpa) {
        return id(send("POST", "/api/students",
                "{\"name\":" + quote(name) + ",\"major\":" + quote(major) + ",\"gpa\":" + gpa + "}"));
    }

    public long createCourse(String name, long instructor, int maxSize, String room) {
        return id(send("POST", "/api/courses", "{\"name\":" + quote(name) + ",\"instructor\":" + instructor
                + ",\"maxSize\":" + maxSize + ",\"room\":" + quote(room) + "}"));
    }

    public void enroll(long courseId, long studentId) {
        send("PUT", "/api/courses/addStudent/" + courseId, Long.toString(studentId));
    }

    public String getStudent(long id) {
        return send("GET", "/api/students/" + id, null);
    }

    private String send(String method, String path, String json) {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(baseUrl + path));
        if (json == null) {
            request.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            request.header("Content-Type", "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(json));
        }
        try {
            HttpResponse<String> response = HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 300) {
                throw new IllegalStateException(method + " " + path + " answered " + response.statusCode()
                        + ": " + response.body());
            }
            return response.body();
        } catch (IOException e) {
            throw new IllegalStateException("Could not reach the app at " + baseUrl, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private static long id(String body) {
        Matcher m = ID.matcher(body);
        if (!m.find()) {
            throw new IllegalStateException("No id in response: " + body);
        }
        return Long.parseLong(m.group(1));
    }

    private static String quote(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }
}
