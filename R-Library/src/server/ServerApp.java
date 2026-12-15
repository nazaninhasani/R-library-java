package server;

import shared.Protocol;
import java.io.BufferedReader;
import java.io.InputStreamReader;

public class ServerApp {
    private static DatabaseManager dbManager;
    private static SessionManager sessionManager;
    private static FundraiserService fundraiserService;
    private static LendService lendService;
    private static BackupService backupService;
    private static ServerTCP serverTCP;
    private static ServerUDP serverUDP;

    private static Thread backupThread;
    private static Thread tcpThread;
    private static Thread udpThread;

    private static boolean isShutdown = false;

    public static void main(String[] args) {
        System.out.println("Starting R-library Server...");

        // Initialize components
        dbManager = new DatabaseManager();
        sessionManager = new SessionManager();
        fundraiserService = new FundraiserService(dbManager, sessionManager);
        lendService = new LendService(dbManager, sessionManager);

        // Recover lending timers
        System.out.println("Checking for pending lending timers...");
        lendService.recoverLendTimers();

        // Start backup service (interval: 5 minutes)
        backupService = new BackupService(dbManager, 5);
        backupThread = new Thread(backupService, "BackupServiceThread");
        backupThread.setDaemon(true);
        backupThread.start();

        // Start TCP Server
        serverTCP = new ServerTCP(Protocol.TCP_PORT, dbManager, sessionManager, fundraiserService, lendService);
        tcpThread = new Thread(serverTCP, "TCPServerThread");
        tcpThread.start();

        // Start UDP Server
        serverUDP = new ServerUDP(Protocol.UDP_PORT, dbManager, sessionManager);
        udpThread = new Thread(serverUDP, "UDPServerThread");
        udpThread.start();

        // Register shutdown hook
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            shutdownGracefully();
        }, "ShutdownHookThread"));

        System.out.println("Server started successfully!");
        System.out.println("Type 'shutdown' or 'exit' and press Enter to terminate the server gracefully.");

        // Read console commands
        try (BufferedReader br = new BufferedReader(new InputStreamReader(System.in))) {
            String line;
            while ((line = br.readLine()) != null) {
                line = line.trim().toLowerCase();
                if (line.equals("shutdown") || line.equals("exit")) {
                    shutdownGracefully();
                    System.exit(0);
                } else if (line.equals("backup")) {
                    System.out.println("Manual backup triggered.");
                    dbManager.saveBackup();
                } else {
                    System.out.println("Unknown command. Type 'shutdown', 'exit', or 'backup'.");
                }
            }
        } catch (Exception e) {
            System.err.println("Console input error: " + e.getMessage());
        }
    }

    private static synchronized void shutdownGracefully() {
        if (isShutdown) return;
        isShutdown = true;

        System.out.println("Shutdown signal received. Terminating server gracefully...");

        // 1. Stop TCP and UDP network services
        if (serverTCP != null) serverTCP.stop();
        if (serverUDP != null) serverUDP.stop();

        // 2. Stop backup service thread
        if (backupService != null) backupService.stop();
        if (backupThread != null) backupThread.interrupt();

        // 3. Stop lending scheduler
        if (lendService != null) lendService.shutdown();

        // 4. Save final state backup
        if (dbManager != null) {
            System.out.println("Saving final system backup...");
            dbManager.saveBackup();
        }

        System.out.println("Graceful shutdown completed successfully. Goodbye!");
    }
}
