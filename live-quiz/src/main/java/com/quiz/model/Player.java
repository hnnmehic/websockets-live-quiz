package com.quiz.model;

import jakarta.websocket.Session;

public class Player {

    private String name;
    private int score;
    private Session session; // Die WebSocket-Verbindung zu genau diesem Client

    public Player(String name, Session session) {
        this.name = name;
        this.score = 0;
        this.session = session;
    }

    public String getName() { return name; }
    public int getScore() { return score; }
    public Session getSession() { return session; }

    public void addPoint() { this.score++; }
}
