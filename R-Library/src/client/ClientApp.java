package client;

import javax.swing.*;
import java.io.BufferedReader;
import java.io.InputStreamReader;

public class ClientApp {
    public static void main(String[] args) {
        String host = "127.0.0.1";
        boolean forceCLI = false;
        for (String arg : args) {
            if (arg.equalsIgnoreCase("--cli")) {
                forceCLI = true;
            } else if (!arg.startsWith("-")) {
                host = arg;
            }
        }

        if (forceCLI || java.awt.GraphicsEnvironment.isHeadless()) {
            System.out.println("Starting CLI Client...");
            ClientCLI cli = new ClientCLI(host);
            cli.start();
            return;
        }

        // We can prompt the user to choose between CLI and GUI
        // To be user-friendly, we can use a JOptionPane selection dialog
        // If there's an active headless environment, fallback to CLI
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception e) {
            // Ignore
        }

        String[] options = {"رابط کاربری گرافیکی (GUI)", "رابط کاربری خط فرمان (CLI)"};
        int choice = JOptionPane.showOptionDialog(
                null,
                "لطفاً نوع رابط کاربری کلاینت را انتخاب کنید:",
                "R-library Client Setup",
                JOptionPane.DEFAULT_OPTION,
                JOptionPane.QUESTION_MESSAGE,
                null,
                options,
                options[0]
        );

        if (choice == 0) {
            // GUI Mode
            System.out.println("Starting GUI Client...");
            final String serverHost = host;
            SwingUtilities.invokeLater(() -> {
                ClientGUI gui = new ClientGUI(serverHost);
                gui.setVisible(true);
            });
        } else {
            // CLI Mode (or closed dialog)
            System.out.println("Starting CLI Client...");
            ClientCLI cli = new ClientCLI(host);
            cli.start();
        }
    }
}
