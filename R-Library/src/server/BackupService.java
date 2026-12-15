package server;

public class BackupService implements Runnable {
    private final DatabaseManager dbManager;
    private final long intervalMs;
    private boolean running = true;

    public BackupService(DatabaseManager dbManager, long intervalMinutes) {
        this.dbManager = dbManager;
        this.intervalMs = intervalMinutes * 60 * 1000;
    }

    @Override
    public void run() {
        System.out.println("Scheduled Backup Service started. Interval: " + (intervalMs / 60000) + " minute(s).");
        while (running) {
            try {
                Thread.sleep(intervalMs);
                if (running) {
                    dbManager.saveBackup();
                }
            } catch (InterruptedException e) {
                // Thread interrupted, likely during shutdown
                break;
            }
        }
        System.out.println("Backup Service stopped.");
    }

    public void stop() {
        this.running = false;
    }
}
