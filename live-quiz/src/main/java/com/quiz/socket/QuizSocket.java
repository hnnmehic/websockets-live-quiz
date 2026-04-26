package com.quiz.socket;

import com.quiz.service.QuizService;
import jakarta.inject.Inject;
import jakarta.websocket.*;
import jakarta.websocket.server.ServerEndpoint;

import java.util.List;
import java.util.Map;

/**
 * @ServerEndpoint("/quiz") registriert diese Klasse als WebSocket-Server.
 * Jeder Client der sich mit ws://localhost:8080/quiz verbindet,
 * bekommt eine eigene Session und löst die @On-Methoden aus.
 */
@ServerEndpoint("/quiz")
public class QuizSocket {

    @Inject
    QuizService quizService;

    /**
     * Wird aufgerufen sobald ein neuer Client die WebSocket-Verbindung öffnet.
     * Wir schicken ihm eine Begrüßung und fordern seinen Namen an.
     */
    @OnOpen
    public void onOpen(Session session) {
        System.out.println("Neue Verbindung: " + session.getId());
        quizService.sendTo(session, """
                {"type":"info","message":"Willkommen! Sende: {\\"type\\":\\"join\\",\\"name\\":\\"DeinName\\"}"}
                """.strip());
    }

    /**
     * Wird aufgerufen wenn ein Client eine Textnachricht schickt.
     * Alle Kommunikation läuft über JSON-Nachrichten mit einem "type"-Feld.
     */
    @OnMessage
    public void onMessage(String rawMessage, Session session) {
        System.out.println("Nachricht von " + session.getId() + ": " + rawMessage);

        // Einfaches JSON-Parsing ohne externe Bibliothek für Klarheit
        String type = extractField(rawMessage, "type");

        switch (type) {

            // --- Spieler betritt das Quiz ---
            case "join" -> {
                String name = extractField(rawMessage, "name");
                quizService.registerPlayer(name, session);
                quizService.broadcast(
                    "{\"type\":\"info\",\"message\":\"" + name + " ist beigetreten!\"}"
                );

                // Wenn bereits eine Frage läuft, schicken wir sie dem neuen Spieler
                QuizService.Question q = quizService.getCurrentQuestion();
                if (q != null) {
                    quizService.sendTo(session, buildQuestionJson(q));
                }
            }

            // --- Host stellt eine neue Frage ---
            // Nachricht: {"type":"question","text":"...","options":["A","B"],"correctAnswer":"A"}
            case "question" -> {
                String text          = extractField(rawMessage, "text");
                String correct       = extractField(rawMessage, "correctAnswer");
                List<String> options = extractArray(rawMessage, "options");

                QuizService.Question question = new QuizService.Question(text, options, correct);
                quizService.setCurrentQuestion(question);

                // Frage an alle senden (correctAnswer wird NICHT mitgeschickt — kein Schummeln!)
                quizService.broadcast(buildQuestionJson(question));
            }

            // --- Spieler sendet eine Antwort ---
            // Nachricht: {"type":"answer","answer":"Wien"}
            case "answer" -> {
                String answer = extractField(rawMessage, "answer");
                com.quiz.model.Player player = quizService.getPlayer(session);

                if (player == null) {
                    quizService.sendTo(session, "{\"type\":\"error\",\"message\":\"Erst beitreten!\"}");
                    return;
                }

                boolean correct = quizService.isCorrect(answer);
                if (correct) {
                    player.addPoint();
                }

                // Ergebnis + aktuelles Leaderboard an alle senden
                String resultJson = buildResultJson(
                    quizService.getCurrentQuestion().correctAnswer(),
                    quizService.getLeaderboard()
                );
                quizService.broadcast(resultJson);
            }

            default -> quizService.sendTo(session,
                "{\"type\":\"error\",\"message\":\"Unbekannter Nachrichtentyp: " + type + "\"}");
        }
    }

    /**
     * Wird aufgerufen wenn ein Client die Verbindung trennt (Tab schließt, Browser zu, etc.)
     */
    @OnClose
    public void onClose(Session session) {
        com.quiz.model.Player player = quizService.getPlayer(session);
        String name = (player != null) ? player.getName() : session.getId();
        quizService.removePlayer(session);
        quizService.broadcast("{\"type\":\"info\",\"message\":\"" + name + " hat das Quiz verlassen.\"}");
        System.out.println("Verbindung geschlossen: " + session.getId());
    }

    /**
     * Wird aufgerufen wenn ein Fehler in der WebSocket-Verbindung auftritt.
     */
    @OnError
    public void onError(Session session, Throwable error) {
        System.err.println("Fehler bei Session " + session.getId() + ": " + error.getMessage());
        quizService.removePlayer(session);
    }

    // ---------------------------------------------------------------
    // Hilfsmethoden zum JSON bauen und parsen
    // ---------------------------------------------------------------

    private String buildQuestionJson(QuizService.Question q) {
        String optionsJson = q.options().stream()
                .map(o -> "\"" + o + "\"")
                .reduce((a, b) -> a + "," + b)
                .orElse("");
        return "{\"type\":\"question\",\"question\":\"" + q.text() + "\",\"options\":[" + optionsJson + "]}";
    }

    private String buildResultJson(String correctAnswer, List<Map<String, Object>> leaderboard) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\"type\":\"result\",\"correctAnswer\":\"").append(correctAnswer).append("\",\"leaderboard\":[");
        for (int i = 0; i < leaderboard.size(); i++) {
            Map<String, Object> entry = leaderboard.get(i);
            sb.append("{\"name\":\"").append(entry.get("name"))
              .append("\",\"score\":").append(entry.get("score")).append("}");
            if (i < leaderboard.size() - 1) sb.append(",");
        }
        sb.append("]}");
        return sb.toString();
    }

    /** Extrahiert einen String-Wert aus einem einfachen JSON-String. */
    private String extractField(String json, String field) {
        String key = "\"" + field + "\"";
        int idx = json.indexOf(key);
        if (idx == -1) return "";
        int colon = json.indexOf(":", idx);
        int start = json.indexOf("\"", colon + 1);
        int end   = json.indexOf("\"", start + 1);
        if (start == -1 || end == -1) return "";
        return json.substring(start + 1, end);
    }

    /** Extrahiert ein String-Array aus einem einfachen JSON-String. */
    private List<String> extractArray(String json, String field) {
        String key = "\"" + field + "\"";
        int idx   = json.indexOf(key);
        int open  = json.indexOf("[", idx);
        int close = json.indexOf("]", open);
        if (open == -1 || close == -1) return List.of();

        String inner = json.substring(open + 1, close);
        return java.util.Arrays.stream(inner.split(","))
                .map(s -> s.trim().replace("\"", ""))
                .filter(s -> !s.isEmpty())
                .toList();
    }
}
