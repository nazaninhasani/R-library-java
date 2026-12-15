package server;

import shared.JSON;
import shared.Protocol;
import java.io.*;
import java.net.Socket;
import java.security.SecureRandom;
import java.util.*;

public class SessionManager {
    private final Map<String, String> tokenToUser = new HashMap<>();
    private final Map<String, String> userToToken = new HashMap<>();
    private final Map<String, Socket> userSockets = new HashMap<>();
    private final SecureRandom random = new SecureRandom();

    public SessionManager() {}

    // Generate Token
    public synchronized String createSession(String username) {
        // Invalidate old session if exists
        String oldToken = userToToken.remove(username);
        if (oldToken != null) {
            tokenToUser.remove(oldToken);
        }

        byte[] bytes = new byte[24];
        random.nextBytes(bytes);
        String token = Base64.getEncoder().encodeToString(bytes);
        
        tokenToUser.put(token, username);
        userToToken.put(username, token);
        return token;
    }

    // Invalidate Session
    public synchronized void invalidateSession(String token) {
        String username = tokenToUser.remove(token);
        if (username != null) {
            userToToken.remove(username);
            userSockets.remove(username);
        }
    }

    public synchronized String getUsername(String token) {
        return tokenToUser.get(token);
    }

    // Sockets Management
    public synchronized void registerSocket(String username, Socket socket) {
        userSockets.put(username, socket);
    }

    public synchronized void removeSocket(String username) {
        userSockets.remove(username);
    }

    public synchronized Socket getSocket(String username) {
        return userSockets.get(username);
    }

    // Push Notification to a single User
    public void pushNotification(String username, String message) {
        Socket socket;
        synchronized (this) {
            socket = userSockets.get(username);
        }
        if (socket != null && !socket.isClosed()) {
            try {
                Map<String, Object> notif = new LinkedHashMap<>();
                notif.put(Protocol.KEY_STATUS, Protocol.NOTIF_TYPE);
                notif.put(Protocol.KEY_MESSAGE, message);
                String rawJson = JSON.stringify(notif) + "\n";

                synchronized (socket) { // Ensure thread-safe socket write
                    OutputStream os = socket.getOutputStream();
                    os.write(rawJson.getBytes("UTF-8"));
                    os.flush();
                }
            } catch (IOException e) {
                System.err.println("Failed to push notification to " + username + ": " + e.getMessage());
                synchronized (this) {
                    userSockets.remove(username);
                }
            }
        }
    }

    // Push Notification to a list of users
    public void broadcastToUsers(Collection<String> usernames, String message) {
        for (String username : usernames) {
            pushNotification(username, message);
        }
    }
}
