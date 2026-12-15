package client;

import shared.JSON;
import shared.Protocol;
import java.io.*;
import java.net.Socket;
import java.util.Map;
import java.util.concurrent.BlockingQueue;

public class ClientListener implements Runnable {
    private final Socket socket;
    private final BufferedReader in;
    private final BlockingQueue<String> responseQueue;
    private NotificationHandler notificationHandler;
    private boolean running = true;

    public interface NotificationHandler {
        void onNotification(String message);
        void onConnectionLost();
    }

    public ClientListener(Socket socket, BlockingQueue<String> responseQueue) throws IOException {
        this.socket = socket;
        this.in = new BufferedReader(new InputStreamReader(socket.getInputStream(), "UTF-8"));
        this.responseQueue = responseQueue;
    }

    public void setNotificationHandler(NotificationHandler handler) {
        this.notificationHandler = handler;
    }

    @Override
    public void run() {
        try {
            String line;
            while (running && (line = in.readLine()) != null) {
                processMessage(line);
            }
        } catch (IOException e) {
            if (running) {
                System.err.println("\n[خطا] اتصال به سرور قطع شد.");
                if (notificationHandler != null) {
                    notificationHandler.onConnectionLost();
                }
            }
        } finally {
            cleanup();
        }
    }

    @SuppressWarnings("unchecked")
    private void processMessage(String rawMsg) {
        try {
            Object parsed = JSON.parse(rawMsg);
            if (parsed instanceof Map) {
                Map<String, Object> map = (Map<String, Object>) parsed;
                String status = (String) map.get(Protocol.KEY_STATUS);
                if (Protocol.NOTIF_TYPE.equals(status)) {
                    String msg = (String) map.get(Protocol.KEY_MESSAGE);
                    if (notificationHandler != null) {
                        notificationHandler.onNotification(msg);
                    } else {
                        // Fallback console display
                        System.out.println("\n🔔 [نوتیفیکیشن]: " + msg);
                        System.out.print("> ");
                    }
                    return;
                }
            }
        } catch (Exception e) {
            // Ignored, might be a standard response that failed to parse
        }
        // It's a standard command response, push to queue
        responseQueue.offer(rawMsg);
    }

    public void stop() {
        this.running = false;
        cleanup();
    }

    private void cleanup() {
        try {
            if (!socket.isClosed()) {
                socket.close();
            }
        } catch (IOException e) {
            // Ignore
        }
    }
}
