package com.quiz.service;

import com.quiz.model.Player;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.websocket.Session;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@ApplicationScoped // Singleton: einmal erstellt, lebt solange die App läuft
public class QuizService {

    // ConcurrentHashMap: thread-sicher, da mehrere WebSocket-Verbindungen gleichzeitig ankommen können
    // Key: Session-ID (eindeutig pro Client), Value: Player-Objekt
    private final Map<String, Player> players = new ConcurrentHashMap<>();

    // Die aktuelle Frage, die der Server gestellt hat
    private Question currentQuestion;

    // ---------------------------------------------------------------
    // Spieler verwalten
    // ---------------------------------------------------------------

    public void registerPlayer(String name, Session session) {
        players.put(session.getId(), new Player(name, session));
    }

    public Player getPlayer(Session session) {
        return players.get(session.getId());
    }

    public void removePlayer(Session session) {
        players.remove(session.getId());
    }

    // ---------------------------------------------------------------
    // Frage stellen
    // ---------------------------------------------------------------

    public void setCurrentQuestion(Question question) {
        this.currentQuestion = question;
    }

    public Question getCurrentQuestion() {
        return currentQuestion;
    }

    public boolean isCorrect(String answer) {
        return currentQuestion != null && currentQuestion.correctAnswer().equals(answer);
    }

    // ---------------------------------------------------------------
    // Nachrichten senden
    // ---------------------------------------------------------------

    /**
     * Sendet eine Nachricht an EINEN bestimmten Client.
     * session.getAsyncRemote().sendText() ist nicht-blockierend (asynchron).
     */
    public void sendTo(Session session, String message) {
        session.getAsyncRemote().sendText(message);
    }

    /**
     * Broadcast: sendet dieselbe Nachricht an ALLE verbundenen Clients.
     * Wir iterieren über alle Player und nutzen ihre jeweilige Session.
     */
    public void broadcast(String message) {
        for (Player player : players.values()) {
            player.getSession().getAsyncRemote().sendText(message);
        }
    }

    // ---------------------------------------------------------------
    // Leaderboard
    // ---------------------------------------------------------------

    public List<Map<String, Object>> getLeaderboard() {
        return players.values().stream()
                .sorted(Comparator.comparingInt(Player::getScore).reversed())
                .map(p -> {
                    Map<String, Object> entry = new LinkedHashMap<>();
                    entry.put("name", p.getName());
                    entry.put("score", p.getScore());
                    return entry;
                })
                .toList();
    }

    // ---------------------------------------------------------------
    // Frage als Record (immutable Datenklasse, Java 16+)
    // ---------------------------------------------------------------

    public record Question(String text, List<String> options, String correctAnswer) {}
}
