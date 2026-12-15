package client;

import shared.JSON;
import shared.Protocol;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.event.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.List;
import java.util.concurrent.*;

public class ClientGUI extends JFrame {
    private final String serverHost;
    private Socket tcpSocket;
    private PrintWriter tcpOut;
    private final BlockingQueue<String> responseQueue = new LinkedBlockingQueue<>();
    private ClientListener listener;

    private String sessionToken = null;
    private String currentUsername = null;
    private String activeClubId = null;
    private String activeClubName = null;

    // Styling Colors (Dark Mode Theme)
    private static final Color COLOR_BG = new Color(30, 30, 36);
    private static final Color COLOR_PANEL = new Color(46, 48, 63);
    private static final Color COLOR_FG = new Color(240, 243, 244);
    private static final Color COLOR_ACCENT = new Color(142, 68, 173); // Purple highlight
    private static final Color COLOR_ACCENT_HOVER = new Color(165, 105, 189);
    private static final Color COLOR_SUCCESS = new Color(46, 204, 113);
    private static final Color COLOR_ERROR = new Color(231, 76, 60);

    // Cards / Panel switching
    private CardLayout cardLayout;
    private JPanel mainContentPanel;

    // Global Labels
    private JLabel balanceLabel;
    private JLabel usernameLabel;
    private JLabel clubTitleLabel;

    // Lists and Tables Model
    private DefaultTableModel marketTableModel;
    private DefaultTableModel unreadTableModel;
    private DefaultTableModel readingTableModel;
    private DefaultTableModel readTableModel;
    private DefaultListModel<String> clubsListModel;
    private DefaultListModel<String> membersListModel;
    private DefaultListModel<String> commentsListModel;
    private DefaultListModel<String> donationsListModel;

    // Fundraiser Labels
    private JLabel frTitleLabel;
    private JLabel frProgressLabel;
    private JProgressBar frProgressBar;

    public ClientGUI(String serverHost) {
        this.serverHost = serverHost;
        setTitle("کتابخانه R-library");
        setSize(900, 650);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLocationRelativeTo(null);
        getContentPane().setBackground(COLOR_BG);

        initNetwork();
        initUI();
    }

    private void initNetwork() {
        try {
            tcpSocket = new Socket(serverHost, Protocol.TCP_PORT);
            tcpOut = new PrintWriter(new OutputStreamWriter(tcpSocket.getOutputStream(), "UTF-8"), true);
            listener = new ClientListener(tcpSocket, responseQueue);

            listener.setNotificationHandler(new ClientListener.NotificationHandler() {
                @Override
                public void onNotification(String message) {
                    SwingUtilities.invokeLater(() -> {
                        JOptionPane.showMessageDialog(ClientGUI.this, 
                            message, "🔔 اعلان سیستم", JOptionPane.INFORMATION_MESSAGE);
                        // Refresh active lists if any
                        refreshDashboard();
                        if (activeClubId != null) {
                            loadClubDetails(activeClubId, activeClubName);
                        }
                    });
                }

                @Override
                public void onConnectionLost() {
                    SwingUtilities.invokeLater(() -> {
                        JOptionPane.showMessageDialog(ClientGUI.this, 
                            "اتصال به سرور قطع شد.", "خطا", JOptionPane.ERROR_MESSAGE);
                        System.exit(1);
                    });
                }
            });

            new Thread(listener).start();
        } catch (IOException e) {
            JOptionPane.showMessageDialog(this, 
                "خطا در اتصال به سرور: " + e.getMessage() + "\nلطفاً مطمئن شوید سرور اجرا شده است.", 
                "خطای ارتباطی", JOptionPane.ERROR_MESSAGE);
            System.exit(1);
        }
    }

    private void initUI() {
        cardLayout = new CardLayout();
        mainContentPanel = new JPanel(cardLayout);
        mainContentPanel.setBackground(COLOR_BG);

        // Add cards
        mainContentPanel.add(createLoginPanel(), "LOGIN");
        mainContentPanel.add(createDashboardPanel(), "DASHBOARD");
        mainContentPanel.add(createClubPanel(), "CLUB");

        add(mainContentPanel);
        cardLayout.show(mainContentPanel, "LOGIN");
    }

    // Modern styled button
    private JButton createStyledButton(String text, Color bg, Color hoverBg) {
        JButton btn = new JButton(text) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                if (getModel().isPressed()) {
                    g2.setColor(bg.darker());
                } else if (getModel().isRollover()) {
                    g2.setColor(hoverBg);
                } else {
                    g2.setColor(bg);
                }
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 10, 10);
                
                // Draw text
                g2.setColor(COLOR_FG);
                g2.setFont(getFont());
                FontMetrics fm = g2.getFontMetrics();
                int x = (getWidth() - fm.stringWidth(getText())) / 2;
                int y = (getHeight() - fm.getHeight()) / 2 + fm.getAscent();
                g2.drawString(getText(), x, y);
                g2.dispose();
            }
        };
        btn.setFont(new Font("Tahoma", Font.BOLD, 12));
        btn.setForeground(COLOR_FG);
        btn.setFocusPainted(false);
        btn.setContentAreaFilled(false);
        btn.setBorderPainted(false);
        btn.setOpaque(false);
        btn.setCursor(new Cursor(Cursor.HAND_CURSOR));
        btn.setBorder(BorderFactory.createEmptyBorder(10, 15, 10, 15));
        return btn;
    }

    private JButton createTabButton(String text, Runnable onClick) {
        JButton btn = new JButton(text) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                
                boolean isActive = Boolean.TRUE.equals(getClientProperty("active"));
                
                // Background color
                if (isActive) {
                    g2.setColor(new Color(60, 62, 78)); // slightly lighter than COLOR_PANEL
                    g2.fillRect(0, 0, getWidth(), getHeight());
                    
                    // Draw a bottom accent line
                    g2.setColor(COLOR_ACCENT);
                    g2.fillRect(0, getHeight() - 4, getWidth(), 4);
                } else if (getModel().isRollover()) {
                    g2.setColor(new Color(52, 54, 70)); // subtle hover background
                    g2.fillRect(0, 0, getWidth(), getHeight());
                }
                
                // Draw text
                g2.setColor(isActive ? COLOR_FG : new Color(180, 185, 200));
                g2.setFont(getFont());
                FontMetrics fm = g2.getFontMetrics();
                int x = (getWidth() - fm.stringWidth(getText())) / 2;
                int y = (getHeight() - fm.getHeight()) / 2 + fm.getAscent();
                g2.drawString(getText(), x, y);
                
                g2.dispose();
            }
        };
        btn.setFont(new Font("Tahoma", Font.BOLD, 13));
        btn.setFocusPainted(false);
        btn.setContentAreaFilled(false);
        btn.setBorderPainted(false);
        btn.setOpaque(false);
        btn.setCursor(new Cursor(Cursor.HAND_CURSOR));
        btn.setBorder(BorderFactory.createEmptyBorder(12, 24, 12, 24));
        btn.putClientProperty("active", false);
        
        btn.addActionListener(e -> onClick.run());
        return btn;
    }

    private JPanel createModernTabbedPane(String[] tabNames, JPanel[] tabPanels) {
        JPanel container = new JPanel(new BorderLayout());
        container.setBackground(COLOR_BG);

        CardLayout cardLayout = new CardLayout();
        JPanel contentPanel = new JPanel(cardLayout);
        contentPanel.setBackground(COLOR_BG);

        JPanel headerPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        headerPanel.setBackground(COLOR_PANEL);
        headerPanel.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(60, 62, 78)));

        JButton[] buttons = new JButton[tabNames.length];
        
        for (int i = 0; i < tabNames.length; i++) {
            String name = tabNames[i];
            contentPanel.add(tabPanels[i], name);
            
            final int index = i;
            buttons[i] = createTabButton(name, () -> {
                cardLayout.show(contentPanel, name);
                for (int j = 0; j < buttons.length; j++) {
                    buttons[j].putClientProperty("active", j == index);
                    buttons[j].repaint();
                }
            });
            headerPanel.add(buttons[i]);
        }
        
        // Set first tab active initially
        if (buttons.length > 0) {
            buttons[0].putClientProperty("active", true);
            cardLayout.show(contentPanel, tabNames[0]);
        }

        container.add(headerPanel, BorderLayout.NORTH);
        container.add(contentPanel, BorderLayout.CENTER);
        return container;
    }

    private void styleTable(JTable table) {
        table.setFont(new Font("Segoe UI", Font.PLAIN, 14));
        table.setForeground(COLOR_FG);
        table.setBackground(COLOR_PANEL);
        table.setRowHeight(35);
        table.setGridColor(new Color(60, 62, 78));
        table.setShowVerticalLines(false);
        table.setSelectionBackground(COLOR_ACCENT);
        table.setSelectionForeground(COLOR_FG);

        // Header Styling
        javax.swing.table.DefaultTableCellRenderer headerRenderer = new javax.swing.table.DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
                super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                setFont(new Font("Segoe UI", Font.BOLD, 14));
                setBackground(new Color(46, 48, 63)); // COLOR_PANEL
                setForeground(COLOR_FG);
                setHorizontalAlignment(JLabel.CENTER);
                setBorder(BorderFactory.createMatteBorder(0, 0, 2, 0, COLOR_ACCENT));
                return this;
            }
        };

        for (int i = 0; i < table.getColumnCount(); i++) {
            table.getColumnModel().getColumn(i).setHeaderRenderer(headerRenderer);
        }

        table.getTableHeader().setReorderingAllowed(false);

        // Center Align Cells
        javax.swing.table.DefaultTableCellRenderer centerRenderer = new javax.swing.table.DefaultTableCellRenderer();
        centerRenderer.setHorizontalAlignment(javax.swing.table.DefaultTableCellRenderer.CENTER);
        for (int i = 0; i < table.getColumnCount(); i++) {
            table.getColumnModel().getColumn(i).setCellRenderer(centerRenderer);
        }
    }

    // CARD 1: Login/Register Panel
    private JPanel createLoginPanel() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBackground(COLOR_BG);
        panel.setBorder(new EmptyBorder(30, 30, 30, 30));

        // Card Container
        JPanel card = new JPanel();
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setBackground(COLOR_PANEL);
        card.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(COLOR_ACCENT, 1),
            new EmptyBorder(35, 45, 35, 45)
        ));

        // Title
        JLabel titleLabel = new JLabel("کتابخانه دیجیتال R-Library");
        titleLabel.setFont(new Font("Tahoma", Font.BOLD, 18));
        titleLabel.setForeground(COLOR_ACCENT);
        titleLabel.setAlignmentX(Component.CENTER_ALIGNMENT);
        card.add(titleLabel);
        card.add(Box.createRigidArea(new Dimension(0, 25)));

        // Username Field Container
        JPanel uPanel = new JPanel(new BorderLayout(5, 5));
        uPanel.setOpaque(false);
        uPanel.setMaximumSize(new Dimension(300, 55));
        JLabel uLabel = new JLabel("نام کاربری:");
        uLabel.setForeground(COLOR_FG);
        uLabel.setFont(new Font("Tahoma", Font.PLAIN, 13));
        JTextField userField = new JTextField();
        userField.setBackground(COLOR_BG);
        userField.setForeground(COLOR_FG);
        userField.setCaretColor(COLOR_FG);
        userField.setFont(new Font("Tahoma", Font.PLAIN, 14));
        userField.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(new Color(80, 80, 100), 1),
            BorderFactory.createEmptyBorder(6, 10, 6, 10)
        ));
        uPanel.add(uLabel, BorderLayout.NORTH);
        uPanel.add(userField, BorderLayout.CENTER);
        card.add(uPanel);
        card.add(Box.createRigidArea(new Dimension(0, 15)));

        // Password Field Container
        JPanel pPanel = new JPanel(new BorderLayout(5, 5));
        pPanel.setOpaque(false);
        pPanel.setMaximumSize(new Dimension(300, 55));
        JLabel pLabel = new JLabel("رمز عبور:");
        pLabel.setForeground(COLOR_FG);
        pLabel.setFont(new Font("Tahoma", Font.PLAIN, 13));
        JPasswordField passField = new JPasswordField();
        passField.setBackground(COLOR_BG);
        passField.setForeground(COLOR_FG);
        passField.setCaretColor(COLOR_FG);
        passField.setFont(new Font("Tahoma", Font.PLAIN, 14));
        passField.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(new Color(80, 80, 100), 1),
            BorderFactory.createEmptyBorder(6, 10, 6, 10)
        ));
        pPanel.add(pLabel, BorderLayout.NORTH);
        pPanel.add(passField, BorderLayout.CENTER);
        card.add(pPanel);
        card.add(Box.createRigidArea(new Dimension(0, 25)));

        // Buttons Container
        JPanel btnPanel = new JPanel(new GridLayout(1, 2, 12, 0));
        btnPanel.setOpaque(false);
        btnPanel.setMaximumSize(new Dimension(300, 40));

        JButton loginBtn = createStyledButton("ورود", COLOR_ACCENT, COLOR_ACCENT_HOVER);
        JButton regBtn = createStyledButton("ثبت‌نام", new Color(52, 152, 219), new Color(41, 128, 185)); // Beautiful Blue for register

        btnPanel.add(loginBtn);
        btnPanel.add(regBtn);
        card.add(btnPanel);

        // Focus listeners to highlight fields
        userField.addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent e) {
                userField.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(COLOR_ACCENT, 1),
                    BorderFactory.createEmptyBorder(6, 10, 6, 10)
                ));
            }
            @Override
            public void focusLost(FocusEvent e) {
                userField.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(new Color(80, 80, 100), 1),
                    BorderFactory.createEmptyBorder(6, 10, 6, 10)
                ));
            }
        });

        passField.addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent e) {
                passField.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(COLOR_ACCENT, 1),
                    BorderFactory.createEmptyBorder(6, 10, 6, 10)
                ));
            }
            @Override
            public void focusLost(FocusEvent e) {
                passField.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(new Color(80, 80, 100), 1),
                    BorderFactory.createEmptyBorder(6, 10, 6, 10)
                ));
            }
        });

        // Actions
        loginBtn.addActionListener(e -> {
            String u = userField.getText().trim();
            String p = new String(passField.getPassword());
            if (u.isEmpty() || p.isEmpty()) {
                JOptionPane.showMessageDialog(this, "لطفاً تمام فیلدها را پر کنید.", "خطا", JOptionPane.WARNING_MESSAGE);
                return;
            }
            try {
                Map<String, Object> data = new LinkedHashMap<>();
                data.put("username", u);
                data.put("password", sha256(p)); // hash
                String raw = sendTCPRequest(Protocol.CMD_LOGIN, data);
                processAuthResponse(raw, true);
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this, ex.getMessage(), "خطای ورود", JOptionPane.ERROR_MESSAGE);
            }
        });

        regBtn.addActionListener(e -> {
            String u = userField.getText().trim();
            String p = new String(passField.getPassword());
            if (u.isEmpty() || p.isEmpty()) {
                JOptionPane.showMessageDialog(this, "لطفاً تمام فیلدها را پر کنید.", "خطا", JOptionPane.WARNING_MESSAGE);
                return;
            }
            try {
                Map<String, Object> data = new LinkedHashMap<>();
                data.put("username", u);
                data.put("password", sha256(p)); // hash
                String raw = sendTCPRequest(Protocol.CMD_REGISTER, data);
                processAuthResponse(raw, false);
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this, ex.getMessage(), "خطای ثبت‌نام", JOptionPane.ERROR_MESSAGE);
            }
        });

        GridBagConstraints gbc = new GridBagConstraints();
        panel.add(card, gbc);
        return panel;
    }

    // CARD 2: Main Dashboard Panel
    private JPanel createDashboardPanel() {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setBackground(COLOR_BG);

        // Header Panel
        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(COLOR_PANEL);
        header.setBorder(new EmptyBorder(10, 15, 10, 15));

        usernameLabel = new JLabel("کاربر: ");
        usernameLabel.setForeground(COLOR_FG);
        usernameLabel.setFont(new Font("Tahoma", Font.BOLD, 14));

        JPanel headerRight = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        headerRight.setOpaque(false);

        balanceLabel = new JLabel("موجودی: ۰ ریال");
        balanceLabel.setForeground(COLOR_SUCCESS);
        balanceLabel.setFont(new Font("Tahoma", Font.BOLD, 14));

        JButton chargeBtn = createStyledButton("شارژ حساب", COLOR_SUCCESS.darker(), COLOR_SUCCESS);
        JButton logoutBtn = createStyledButton("خروج", COLOR_ERROR, COLOR_ERROR.brighter());

        headerRight.add(balanceLabel);
        headerRight.add(chargeBtn);
        headerRight.add(logoutBtn);

        header.add(usernameLabel, BorderLayout.WEST);
        header.add(headerRight, BorderLayout.EAST);

        // Tabs
        JPanel tabbedPane = createModernTabbedPane(
            new String[]{"بازار کتاب", "کتاب‌های مطالعه‌نشده", "کتاب‌های در حال مطالعه", "کتاب‌های مطالعه‌شده", "باشگاه‌های کتابخوانی"},
            new JPanel[]{
                createMarketTab(), 
                createLibraryCategoryTab("NOT_READ"), 
                createLibraryCategoryTab("READING"), 
                createLibraryCategoryTab("READ"), 
                createClubsTab()
            }
        );

        panel.add(header, BorderLayout.NORTH);
        panel.add(tabbedPane, BorderLayout.CENTER);

        // Listeners
        chargeBtn.addActionListener(e -> {
            String val = JOptionPane.showInputDialog(this, "مبلغ شارژ (ریال):");
            if (val != null) {
                try {
                    long amt = Long.parseLong(val.trim());
                    Map<String, Object> data = new LinkedHashMap<>();
                    data.put("amount", amt);
                    String resp = sendTCPRequest(Protocol.CMD_CHARGE, data);
                    Map<String, Object> map = (Map<String, Object>) JSON.parse(resp);
                    if (Protocol.STATUS_SUCCESS.equals(map.get(Protocol.KEY_STATUS))) {
                        JOptionPane.showMessageDialog(this, "حساب با موفقیت شارژ شد.");
                        refreshDashboard();
                    } else {
                        JOptionPane.showMessageDialog(this, map.get(Protocol.KEY_MESSAGE), "خطا", JOptionPane.ERROR_MESSAGE);
                    }
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(this, "مبلغ نامعتبر است.", "خطا", JOptionPane.ERROR_MESSAGE);
                }
            }
        });

        logoutBtn.addActionListener(e -> {
            try {
                sendTCPRequest(Protocol.CMD_LOGOUT, null);
            } catch (Exception ex) {
                // Ignore network issues on logout
            }
            sessionToken = null;
            currentUsername = null;
            cardLayout.show(mainContentPanel, "LOGIN");
        });

        return panel;
    }

    // Dashboard Tabs creation
    private JPanel createMarketTab() {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setBackground(COLOR_BG);

        String[] cols = {"شناسه", "عنوان", "نویسنده", "صفحات", "ژانر", "قیمت (ریال)"};
        marketTableModel = new DefaultTableModel(cols, 0) {
            @Override
            public boolean isCellEditable(int r, int c) { return false; }
        };
        JTable table = new JTable(marketTableModel);
        styleTable(table);
        table.setFillsViewportHeight(true);
        panel.add(new JScrollPane(table), BorderLayout.CENTER);

        JPanel controlPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        controlPanel.setBackground(COLOR_BG);
        JButton buyBtn = createStyledButton("خرید کتاب انتخاب‌شده", COLOR_ACCENT, COLOR_ACCENT_HOVER);
        controlPanel.add(buyBtn);
        panel.add(controlPanel, BorderLayout.SOUTH);

        buyBtn.addActionListener(e -> {
            int row = table.getSelectedRow();
            if (row == -1) {
                JOptionPane.showMessageDialog(this, "لطفاً ابتدا یک کتاب را انتخاب کنید.", "هشدار", JOptionPane.WARNING_MESSAGE);
                return;
            }
            String bookId = (String) marketTableModel.getValueAt(row, 0);
            try {
                Map<String, Object> data = new LinkedHashMap<>();
                data.put("bookId", bookId);
                String resp = sendTCPRequest(Protocol.CMD_BUY_BOOK, data);
                Map<String, Object> map = (Map<String, Object>) JSON.parse(resp);
                if (Protocol.STATUS_SUCCESS.equals(map.get(Protocol.KEY_STATUS))) {
                    String msg = (String) map.get(Protocol.KEY_MESSAGE);
                    JOptionPane.showMessageDialog(this, msg != null ? msg : "کتاب با موفقیت خریداری شد.");
                    refreshDashboard();
                } else {
                    JOptionPane.showMessageDialog(this, map.get(Protocol.KEY_MESSAGE), "خطا", JOptionPane.ERROR_MESSAGE);
                }
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this, ex.getMessage(), "خطا", JOptionPane.ERROR_MESSAGE);
            }
        });

        return panel;
    }

    private JPanel createLibraryCategoryTab(String cat) {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setBackground(COLOR_BG);

        String[] cols = {"شناسه", "عنوان", "پیشرفت", "وضعیت امانت"};
        DefaultTableModel model = new DefaultTableModel(cols, 0) {
            @Override
            public boolean isCellEditable(int r, int c) { return false; }
        };
        
        if (cat.equals("NOT_READ")) {
            unreadTableModel = model;
        } else if (cat.equals("READING")) {
            readingTableModel = model;
        } else if (cat.equals("READ")) {
            readTableModel = model;
        }

        JTable table = new JTable(model);
        styleTable(table);
        table.setFillsViewportHeight(true);
        panel.add(new JScrollPane(table), BorderLayout.CENTER);

        JPanel controlPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        controlPanel.setBackground(COLOR_BG);
        JButton progBtn = createStyledButton("ثبت پیشرفت مطالعه", COLOR_ACCENT, COLOR_ACCENT_HOVER);
        JButton lendBtn = createStyledButton("امانت دادن کتاب", COLOR_SUCCESS.darker(), COLOR_SUCCESS);
        controlPanel.add(progBtn);
        controlPanel.add(lendBtn);
        panel.add(controlPanel, BorderLayout.SOUTH);

        progBtn.addActionListener(e -> {
            int row = table.getSelectedRow();
            if (row == -1) {
                JOptionPane.showMessageDialog(this, "لطفاً ابتدا یک کتاب را انتخاب کنید.", "هشدار", JOptionPane.WARNING_MESSAGE);
                return;
            }
            String bookId = (String) model.getValueAt(row, 0);
            String val = JOptionPane.showInputDialog(this, "صفحه مطالعه‌شده فعلی:");
            if (val != null) {
                try {
                    int p = Integer.parseInt(val.trim());
                    Map<String, Object> data = new LinkedHashMap<>();
                    data.put("bookId", bookId);
                    data.put("page", p);
                    String resp = sendTCPRequest(Protocol.CMD_SUBMIT_PROGRESS, data);
                    Map<String, Object> map = (Map<String, Object>) JSON.parse(resp);
                    if (Protocol.STATUS_SUCCESS.equals(map.get(Protocol.KEY_STATUS))) {
                        JOptionPane.showMessageDialog(this, "پیشرفت ثبت شد.");
                        refreshDashboard();
                    } else {
                        JOptionPane.showMessageDialog(this, map.get(Protocol.KEY_MESSAGE), "خطا", JOptionPane.ERROR_MESSAGE);
                    }
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(this, "مقدار صفحه نامعتبر است.", "خطا", JOptionPane.ERROR_MESSAGE);
                }
            }
        });

        lendBtn.addActionListener(e -> {
            int row = table.getSelectedRow();
            if (row == -1) {
                JOptionPane.showMessageDialog(this, "لطفاً ابتدا یک کتاب را انتخاب کنید.", "هشدار", JOptionPane.WARNING_MESSAGE);
                return;
            }
            String bookId = (String) model.getValueAt(row, 0);
            String targetUser = JOptionPane.showInputDialog(this, "نام کاربری گیرنده کتاب (امانت‌گیرنده):");
            if (targetUser != null && !targetUser.trim().isEmpty()) {
                try {
                    Map<String, Object> data = new LinkedHashMap<>();
                    data.put("borrower", targetUser.trim());
                    data.put("bookId", bookId);
                    String resp = sendTCPRequest(Protocol.CMD_LEND_BOOK, data);
                    Map<String, Object> map = (Map<String, Object>) JSON.parse(resp);
                    if (Protocol.STATUS_SUCCESS.equals(map.get(Protocol.KEY_STATUS))) {
                        JOptionPane.showMessageDialog(this, "کتاب با موفقیت به مدت ۳ دقیقه امانت داده شد.");
                        refreshDashboard();
                    } else {
                        JOptionPane.showMessageDialog(this, map.get(Protocol.KEY_MESSAGE), "خطا", JOptionPane.ERROR_MESSAGE);
                    }
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(this, ex.getMessage(), "خطا", JOptionPane.ERROR_MESSAGE);
                }
            }
        });

        return panel;
    }

    private JPanel createClubsTab() {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setBackground(COLOR_BG);

        clubsListModel = new DefaultListModel<>();
        JList<String> list = new JList<>(clubsListModel);
        list.setBackground(COLOR_PANEL);
        list.setForeground(COLOR_FG);
        list.setFont(new Font("Segoe UI", Font.PLAIN, 14));
        panel.add(new JScrollPane(list), BorderLayout.CENTER);

        JPanel controlPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        controlPanel.setBackground(COLOR_BG);
        JButton createClubBtn = createStyledButton("ایجاد باشگاه جدید", COLOR_SUCCESS.darker(), COLOR_SUCCESS);
        JButton viewClubBtn = createStyledButton("ورود به باشگاه", COLOR_ACCENT, COLOR_ACCENT_HOVER);
        JButton totalClubsBtn = createStyledButton("مشاهده تمام باشگاه‌ها", COLOR_PANEL, COLOR_PANEL.brighter());

        controlPanel.add(createClubBtn);
        controlPanel.add(viewClubBtn);
        controlPanel.add(totalClubsBtn);
        panel.add(controlPanel, BorderLayout.SOUTH);

        createClubBtn.addActionListener(e -> {
            String name = JOptionPane.showInputDialog(this, "نام باشگاه جدید:");
            if (name != null && !name.trim().isEmpty()) {
                try {
                    Map<String, Object> data = new LinkedHashMap<>();
                    data.put("name", name.trim());
                    String resp = sendTCPRequest(Protocol.CMD_CREATE_CLUB, data);
                    Map<String, Object> map = (Map<String, Object>) JSON.parse(resp);
                    if (Protocol.STATUS_SUCCESS.equals(map.get(Protocol.KEY_STATUS))) {
                        JOptionPane.showMessageDialog(this, "باشگاه با موفقیت ایجاد شد.");
                        refreshDashboard();
                    } else {
                        JOptionPane.showMessageDialog(this, map.get(Protocol.KEY_MESSAGE), "خطا", JOptionPane.ERROR_MESSAGE);
                    }
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(this, ex.getMessage(), "خطا", JOptionPane.ERROR_MESSAGE);
                }
            }
        });

        viewClubBtn.addActionListener(e -> {
            String selected = list.getSelectedValue();
            if (selected == null) {
                JOptionPane.showMessageDialog(this, "لطفاً ابتدا یک باشگاه را انتخاب کنید.", "هشدار", JOptionPane.WARNING_MESSAGE);
                return;
            }
            // Parse ID from formatting
            int start = selected.indexOf("[") + 1;
            int end = selected.indexOf("]");
            if (start > 0 && end > start) {
                String clubId = selected.substring(start, end);
                String clubName = selected.substring(end + 2).replaceAll("<[^>]*>", "").trim();
                try {
                    Map<String, Object> data = new LinkedHashMap<>();
                    data.put("clubId", clubId);
                    String resp = sendTCPRequest(Protocol.CMD_VIEW_CLUB, data);
                    Map<String, Object> map = (Map<String, Object>) JSON.parse(resp);
                    if (Protocol.STATUS_SUCCESS.equals(map.get(Protocol.KEY_STATUS))) {
                        loadClubDetails(clubId, clubName);
                        cardLayout.show(mainContentPanel, "CLUB");
                    } else {
                        JOptionPane.showMessageDialog(this, map.get(Protocol.KEY_MESSAGE), "خطا", JOptionPane.ERROR_MESSAGE);
                    }
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(this, ex.getMessage(), "خطا", JOptionPane.ERROR_MESSAGE);
                }
            }
        });

        totalClubsBtn.addActionListener(e -> {
            try {
                String resp = sendUDPQuery(Protocol.CMD_TOTAL_LIST_CLUBS, null);
                Map<String, Object> map = (Map<String, Object>) JSON.parse(resp);
                if (Protocol.STATUS_SUCCESS.equals(map.get(Protocol.KEY_STATUS))) {
                    List<Object> clubs = (List<Object>) ((Map<String, Object>) map.get(Protocol.KEY_DATA)).get("clubs");
                    StringBuilder sb = new StringBuilder();
                    sb.append("لیست کل باشگاه‌ها:\n");
                    for (Object c : clubs) {
                        Map<String, Object> cm = (Map<String, Object>) c;
                        sb.append("[").append(cm.get("id")).append("] ").append(cm.get("name")).append("\n");
                    }
                    String clubId = JOptionPane.showInputDialog(this, sb.toString() + "\nشناسه باشگاهی که می‌خواهید عضو شوید:");
                    if (clubId != null && !clubId.trim().isEmpty()) {
                        Map<String, Object> data = new LinkedHashMap<>();
                        data.put("clubId", clubId.trim());
                        String jResp = sendTCPRequest(Protocol.CMD_JOIN, data);
                        Map<String, Object> jMap = (Map<String, Object>) JSON.parse(jResp);
                        JOptionPane.showMessageDialog(this, jMap.get(Protocol.KEY_MESSAGE));
                    }
                }
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this, ex.getMessage(), "خطا", JOptionPane.ERROR_MESSAGE);
            }
        });

        return panel;
    }

    // CARD 3: Club Details Panel
    private JPanel createClubPanel() {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setBackground(COLOR_BG);

        // Header
        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(COLOR_PANEL);
        header.setBorder(new EmptyBorder(10, 15, 10, 15));

        clubTitleLabel = new JLabel("باشگاه: ");
        clubTitleLabel.setForeground(COLOR_FG);
        clubTitleLabel.setFont(new Font("Tahoma", Font.BOLD, 14));
        
        JButton backBtn = createStyledButton("بازگشت به منوی اصلی", COLOR_ERROR, COLOR_ERROR.brighter());
        header.add(clubTitleLabel, BorderLayout.WEST);
        header.add(backBtn, BorderLayout.EAST);

        backBtn.addActionListener(e -> {
            activeClubId = null;
            activeClubName = null;
            refreshDashboard();
            cardLayout.show(mainContentPanel, "DASHBOARD");
        });

        // Tab 1: members & management
        JPanel membersTab = new JPanel(new BorderLayout());
        membersTab.setBackground(COLOR_BG);
        membersListModel = new DefaultListModel<>();
        JList<String> membersList = new JList<>(membersListModel);
        membersList.setBackground(COLOR_PANEL);
        membersList.setForeground(COLOR_FG);
        membersList.setFont(new Font("Segoe UI", Font.PLAIN, 14));
        membersTab.add(new JScrollPane(membersList), BorderLayout.CENTER);

        JPanel membersCtrl = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        membersCtrl.setBackground(COLOR_BG);
        JButton acceptJoinBtn = createStyledButton("تأیید درخواست عضویت", COLOR_SUCCESS.darker(), COLOR_SUCCESS);
        JButton denyJoinBtn = createStyledButton("رد درخواست عضویت", COLOR_ERROR, COLOR_ERROR.brighter());
        JButton kickBtn = createStyledButton("اخراج عضو", COLOR_PANEL, COLOR_PANEL.brighter());
        membersCtrl.add(acceptJoinBtn);
        membersCtrl.add(denyJoinBtn);
        membersCtrl.add(kickBtn);
        membersTab.add(membersCtrl, BorderLayout.SOUTH);

        // Tab 2: Comments
        JPanel commentsTab = new JPanel(new BorderLayout());
        commentsTab.setBackground(COLOR_BG);
        commentsListModel = new DefaultListModel<>();
        JList<String> commentsList = new JList<>(commentsListModel);
        commentsList.setBackground(COLOR_PANEL);
        commentsList.setForeground(COLOR_FG);
        commentsList.setFont(new Font("Segoe UI", Font.PLAIN, 14));
        commentsTab.add(new JScrollPane(commentsList), BorderLayout.CENTER);

        JPanel addCommentPanel = new JPanel(new BorderLayout(10, 0));
        addCommentPanel.setBackground(COLOR_BG);
        addCommentPanel.setBorder(BorderFactory.createEmptyBorder(10, 0, 10, 0));
        JTextField commentField = new JTextField();
        commentField.setBackground(COLOR_PANEL);
        commentField.setForeground(COLOR_FG);
        commentField.setCaretColor(COLOR_FG);
        commentField.setFont(new Font("Segoe UI", Font.PLAIN, 14));
        commentField.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(new Color(60, 62, 78), 1),
            BorderFactory.createEmptyBorder(8, 10, 8, 10)
        ));
        JButton sendCommentBtn = createStyledButton("ثبت نظر", COLOR_ACCENT, COLOR_ACCENT_HOVER);
        sendCommentBtn.setFont(new Font("Segoe UI", Font.BOLD, 14));
        addCommentPanel.add(commentField, BorderLayout.CENTER);
        addCommentPanel.add(sendCommentBtn, BorderLayout.EAST);
        commentsTab.add(addCommentPanel, BorderLayout.SOUTH);

        // Tab 3: Fundraisers
        JPanel frTab = new JPanel(new GridBagLayout());
        frTab.setBackground(COLOR_BG);

        JPanel frCard = new JPanel(new GridBagLayout());
        frCard.setBackground(COLOR_PANEL);
        frCard.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(COLOR_ACCENT, 1),
            new EmptyBorder(25, 25, 25, 25)
        ));

        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1.0;
        c.insets = new Insets(0, 0, 10, 0);

        frTitleLabel = new JLabel("کمپین فعالی وجود ندارد.");
        frTitleLabel.setForeground(COLOR_FG);
        frTitleLabel.setFont(new Font("Segoe UI", Font.BOLD, 16));
        frCard.add(frTitleLabel, c);

        c.gridy++;
        frProgressLabel = new JLabel("مبلغ: ۰ / ۰ ریال");
        frProgressLabel.setForeground(COLOR_SUCCESS);
        frProgressLabel.setFont(new Font("Segoe UI", Font.PLAIN, 14));
        frCard.add(frProgressLabel, c);

        c.gridy++;
        frProgressBar = new JProgressBar(0, 100);
        frProgressBar.setStringPainted(true);
        frProgressBar.setPreferredSize(new Dimension(300, 22));
        frProgressBar.setBackground(COLOR_BG);
        frProgressBar.setForeground(COLOR_SUCCESS);
        frProgressBar.setBorder(BorderFactory.createLineBorder(new Color(60, 62, 78)));
        frCard.add(frProgressBar, c);

        c.gridy++;
        c.insets = new Insets(10, 0, 15, 0);
        JPanel frActions = new JPanel(new FlowLayout(FlowLayout.CENTER, 15, 0));
        frActions.setOpaque(false);
        JButton createFrBtn = createStyledButton("شروع کمپین برای یک کتاب", COLOR_ACCENT, COLOR_ACCENT_HOVER);
        JButton donateBtn = createStyledButton("دونیت به کمپین", COLOR_SUCCESS.darker(), COLOR_SUCCESS);
        frActions.add(createFrBtn);
        frActions.add(donateBtn);
        frCard.add(frActions, c);

        c.gridy++;
        c.insets = new Insets(10, 0, 5, 0);
        JLabel donationsTitle = new JLabel("تاریخچه دونیت‌ها:");
        donationsTitle.setForeground(COLOR_FG);
        donationsTitle.setFont(new Font("Segoe UI", Font.BOLD, 14));
        frCard.add(donationsTitle, c);

        c.gridy++;
        c.fill = GridBagConstraints.BOTH;
        c.weighty = 1.0;
        c.insets = new Insets(0, 0, 0, 0);
        donationsListModel = new DefaultListModel<>();
        JList<String> donationsList = new JList<>(donationsListModel);
        donationsList.setBackground(COLOR_BG);
        donationsList.setForeground(COLOR_FG);
        donationsList.setFont(new Font("Segoe UI", Font.PLAIN, 13));

        JScrollPane scrollPane = new JScrollPane(donationsList);
        scrollPane.setPreferredSize(new Dimension(300, 180));
        scrollPane.setBorder(BorderFactory.createLineBorder(new Color(60, 62, 78)));
        frCard.add(scrollPane, c);

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.weightx = 1.0;
        gbc.weighty = 1.0;
        gbc.fill = GridBagConstraints.BOTH;
        gbc.insets = new Insets(10, 10, 10, 10);
        frTab.add(frCard, gbc);

        // Tabs inside club
        JPanel clubTabbed = createModernTabbedPane(
            new String[]{"اعضا", "بخش نظرات", "کمپین جمع‌آوری مالی"},
            new JPanel[]{membersTab, commentsTab, frTab}
        );

        panel.add(header, BorderLayout.NORTH);
        panel.add(clubTabbed, BorderLayout.CENTER);

        // Listeners for Club management
        acceptJoinBtn.addActionListener(e -> {
            String u = JOptionPane.showInputDialog(this, "نام کاربری مورد نظر برای پذیرش:");
            if (u != null && !u.trim().isEmpty()) {
                try {
                    Map<String, Object> data = new LinkedHashMap<>();
                    data.put("clubId", activeClubId);
                    data.put("userId", u.trim());
                    String resp = sendTCPRequest(Protocol.CMD_ACCEPT_JOIN, data);
                    Map<String, Object> map = (Map<String, Object>) JSON.parse(resp);
                    JOptionPane.showMessageDialog(this, map.get(Protocol.KEY_MESSAGE));
                    loadClubDetails(activeClubId, activeClubName);
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(this, ex.getMessage(), "خطا", JOptionPane.ERROR_MESSAGE);
                }
            }
        });

        denyJoinBtn.addActionListener(e -> {
            String u = JOptionPane.showInputDialog(this, "نام کاربری مورد نظر برای رد:");
            if (u != null && !u.trim().isEmpty()) {
                try {
                    Map<String, Object> data = new LinkedHashMap<>();
                    data.put("clubId", activeClubId);
                    data.put("userId", u.trim());
                    String resp = sendTCPRequest(Protocol.CMD_DENY_JOIN, data);
                    Map<String, Object> map = (Map<String, Object>) JSON.parse(resp);
                    JOptionPane.showMessageDialog(this, map.get(Protocol.KEY_MESSAGE));
                    loadClubDetails(activeClubId, activeClubName);
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(this, ex.getMessage(), "خطا", JOptionPane.ERROR_MESSAGE);
                }
            }
        });

        kickBtn.addActionListener(e -> {
            String u = JOptionPane.showInputDialog(this, "نام کاربری برای اخراج:");
            if (u != null && !u.trim().isEmpty()) {
                try {
                    Map<String, Object> data = new LinkedHashMap<>();
                    data.put("clubId", activeClubId);
                    data.put("userId", u.trim());
                    String resp = sendTCPRequest(Protocol.CMD_REMOVE_MEMBER, data);
                    Map<String, Object> map = (Map<String, Object>) JSON.parse(resp);
                    JOptionPane.showMessageDialog(this, map.get(Protocol.KEY_MESSAGE));
                    loadClubDetails(activeClubId, activeClubName);
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(this, ex.getMessage(), "خطا", JOptionPane.ERROR_MESSAGE);
                }
            }
        });

        sendCommentBtn.addActionListener(e -> {
            String txt = commentField.getText().trim();
            if (txt.isEmpty()) return;
            try {
                Map<String, Object> data = new LinkedHashMap<>();
                data.put("clubId", activeClubId);
                data.put("text", txt);
                String resp = sendTCPRequest(Protocol.CMD_ADD_COMMENT, data);
                Map<String, Object> map = (Map<String, Object>) JSON.parse(resp);
                if (Protocol.STATUS_SUCCESS.equals(map.get(Protocol.KEY_STATUS))) {
                    commentField.setText("");
                    loadComments(activeClubId);
                } else {
                    JOptionPane.showMessageDialog(this, map.get(Protocol.KEY_MESSAGE), "خطا", JOptionPane.ERROR_MESSAGE);
                }
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this, ex.getMessage(), "خطا", JOptionPane.ERROR_MESSAGE);
            }
        });

        createFrBtn.addActionListener(e -> {
            String bookId = JOptionPane.showInputDialog(this, "شناسه کتاب:");
            if (bookId != null && !bookId.trim().isEmpty()) {
                try {
                    Map<String, Object> data = new LinkedHashMap<>();
                    data.put("clubId", activeClubId);
                    data.put("bookId", bookId.trim());
                    String resp = sendTCPRequest(Protocol.CMD_CREATE_FUNDRAISER, data);
                    Map<String, Object> map = (Map<String, Object>) JSON.parse(resp);
                    JOptionPane.showMessageDialog(this, map.get(Protocol.KEY_MESSAGE));
                    loadFundraiser(activeClubId, bookId.trim());
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(this, ex.getMessage(), "خطا", JOptionPane.ERROR_MESSAGE);
                }
            }
        });

        donateBtn.addActionListener(e -> {
            String bookId = JOptionPane.showInputDialog(this, "شناسه کتاب کمپین:");
            if (bookId == null || bookId.trim().isEmpty()) return;
            String amtStr = JOptionPane.showInputDialog(this, "مبلغ اهدایی (ریال):");
            if (amtStr != null && !amtStr.trim().isEmpty()) {
                try {
                    long amt = Long.parseLong(amtStr.trim());
                    Map<String, Object> data = new LinkedHashMap<>();
                    data.put("clubId", activeClubId);
                    data.put("bookId", bookId.trim());
                    data.put("amount", amt);
                    String resp = sendTCPRequest(Protocol.CMD_DONATE, data);
                    Map<String, Object> map = (Map<String, Object>) JSON.parse(resp);
                    JOptionPane.showMessageDialog(this, map.get(Protocol.KEY_MESSAGE));
                    loadFundraiser(activeClubId, bookId.trim());
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(this, ex.getMessage(), "خطا", JOptionPane.ERROR_MESSAGE);
                }
            }
        });

        return panel;
    }

    // Refreshes dashboard data using UDP (except state changes)
    private void refreshDashboard() {
        if (sessionToken == null) return;
        usernameLabel.setText("کاربر: " + currentUsername);

        try {
            // 1. Balance
            String bResp = sendUDPQuery(Protocol.CMD_SHOW_BALANCE, null);
            Map<String, Object> bMap = (Map<String, Object>) JSON.parse(bResp);
            if (Protocol.STATUS_SUCCESS.equals(bMap.get(Protocol.KEY_STATUS))) {
                long bal = ((Number) ((Map<String, Object>) bMap.get(Protocol.KEY_DATA)).get("balance")).longValue();
                balanceLabel.setText("موجودی: " + bal + " ریال");
            }

            // 2. Market Table
            String mResp = sendUDPQuery(Protocol.CMD_MARKET_BOOKS, null);
            Map<String, Object> mMap = (Map<String, Object>) JSON.parse(mResp);
            if (Protocol.STATUS_SUCCESS.equals(mMap.get(Protocol.KEY_STATUS))) {
                List<Object> books = (List<Object>) ((Map<String, Object>) mMap.get(Protocol.KEY_DATA)).get("books");
                marketTableModel.setRowCount(0);
                for (Object b : books) {
                    Map<String, Object> bm = (Map<String, Object>) b;
                    marketTableModel.addRow(new Object[]{
                            bm.get("id"), bm.get("title"), bm.get("author"),
                            bm.get("totalPages"), bm.get("genre"), bm.get("price")
                    });
                }
            }

            // 3. Library Tables
            loadLibraryCategoryToTable("NOT_READ");
            loadLibraryCategoryToTable("READING");
            loadLibraryCategoryToTable("READ");

            // 4. Clubs List
            String cResp = sendUDPQuery(Protocol.CMD_LIST_CLUBS, null);
            Map<String, Object> cMap = (Map<String, Object>) JSON.parse(cResp);
            if (Protocol.STATUS_SUCCESS.equals(cMap.get(Protocol.KEY_STATUS))) {
                List<Object> clubs = (List<Object>) ((Map<String, Object>) cMap.get(Protocol.KEY_DATA)).get("clubs");
                clubsListModel.clear();
                for (Object c : clubs) {
                    Map<String, Object> cm = (Map<String, Object>) c;
                    clubsListModel.addElement("<html><span style='font-family: Segoe UI, Tahoma; font-size: 14px; color: #E5E9F0;'><b>[" + cm.get("id") + "]</b> <span style='color: #88C0D0; font-weight: bold;'>" + cm.get("name") + "</span></span></html>");
                }
            }

        } catch (Exception e) {
            System.err.println("Dashboard refresh error: " + e.getMessage());
        }
    }

    private void loadLibraryCategoryToTable(String cat) {
        try {
            String command = "";
            DefaultTableModel targetModel = null;
            if (cat.equals("NOT_READ")) {
                command = Protocol.CMD_LIST_NOT_READ;
                targetModel = unreadTableModel;
            } else if (cat.equals("READING")) {
                command = Protocol.CMD_LIST_READING;
                targetModel = readingTableModel;
            } else if (cat.equals("READ")) {
                command = Protocol.CMD_LIST_READ;
                targetModel = readTableModel;
            }

            if (targetModel == null) return;
            targetModel.setRowCount(0);

            String resp = sendUDPQuery(command, null);
            Map<String, Object> map = (Map<String, Object>) JSON.parse(resp);
            if (Protocol.STATUS_SUCCESS.equals(map.get(Protocol.KEY_STATUS))) {
                List<Object> books = (List<Object>) ((Map<String, Object>) map.get(Protocol.KEY_DATA)).get("books");
                for (Object b : books) {
                    Map<String, Object> bm = (Map<String, Object>) b;
                    String progress = bm.get("currentPage") + " / " + bm.get("totalPages");
                    
                    String lendState = "شخصی";
                    if (Boolean.TRUE.equals(bm.get("locked"))) {
                        lendState = "امانت به " + bm.get("lentTo");
                    } else if (bm.get("borrowedFrom") != null) {
                        lendState = "امانتی از " + bm.get("borrowedFrom");
                    }
                    targetModel.addRow(new Object[]{bm.get("id"), bm.get("title"), progress, lendState});
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void loadClubDetails(String clubId, String clubName) {
        activeClubId = clubId;
        activeClubName = clubName;
        clubTitleLabel.setText("باشگاه: " + clubName + " (شناسه: " + clubId + ")");

        try {
            // Load members
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("clubId", clubId);
            String resp = sendTCPRequest(Protocol.CMD_CLUB_MEMBERS, data);
            Map<String, Object> map = (Map<String, Object>) JSON.parse(resp);
            if (Protocol.STATUS_SUCCESS.equals(map.get(Protocol.KEY_STATUS))) {
                Map<String, Object> d = (Map<String, Object>) map.get(Protocol.KEY_DATA);
                List<Object> members = (List<Object>) d.get("members");
                String owner = (String) d.get("ownerUsername");
                List<Object> pending = (List<Object>) d.get("pendingRequests");

                membersListModel.clear();
                membersListModel.addElement("<html><span style='font-family: Segoe UI, Tahoma; font-size: 14px; color: #EBCB8B;'>👑 <b>مالک:</b> <span style='color: #ECEFF4;'>" + owner + "</span></span></html>");
                for (Object m : members) {
                    String u = (String) m;
                    if (!u.equals(owner)) {
                        membersListModel.addElement("<html><span style='font-family: Segoe UI, Tahoma; font-size: 14px; color: #88C0D0;'>👤 <b>عضو:</b> <span style='color: #ECEFF4;'>" + u + "</span></span></html>");
                    }
                }
                if (pending != null && currentUsername.equals(owner)) {
                    for (Object p : pending) {
                        membersListModel.addElement("⏳ درخواست عضویت: " + p);
                    }
                }
            }

            // Load comments
            loadComments(clubId);

        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void loadComments(String clubId) {
        try {
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("clubId", clubId);
            String resp = sendUDPQuery(Protocol.CMD_VIEW_COMMENTS, data);
            Map<String, Object> map = (Map<String, Object>) JSON.parse(resp);
            if (Protocol.STATUS_SUCCESS.equals(map.get(Protocol.KEY_STATUS))) {
                List<Object> comments = (List<Object>) ((Map<String, Object>) map.get(Protocol.KEY_DATA)).get("comments");
                commentsListModel.clear();
                for (Object c : comments) {
                    Map<String, Object> cm = (Map<String, Object>) c;
                    java.util.Date d = new java.util.Date(((Number) cm.get("timestamp")).longValue());
                    java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat("yyyy/MM/dd HH:mm:ss");
                    String dateStr = sdf.format(d);
                    String text = (String) cm.get("text");
                    commentsListModel.addElement("<html><div style='margin-bottom: 8px;'><span style='font-family: Segoe UI, Tahoma; font-size: 13px; color: #ECEFF4;'>"
                            + "👤 <b style='color: #88C0D0;'>" + cm.get("username") + "</b> "
                            + "<span style='color: #4C566A;'>|</span> "
                            + "<span style='color: #D8DEE9; font-size: 11px;'>" + dateStr + "</span> : "
                            + "<br>&nbsp;&nbsp;&nbsp;&nbsp;<span style='color: #E5E9F0; font-size: 14px; font-weight: 500;'>" + text + "</span>"
                            + "</span></div></html>");
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void loadFundraiser(String clubId, String bookId) {
        try {
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("clubId", clubId);
            data.put("bookId", bookId);
            String resp = sendUDPQuery(Protocol.CMD_VIEW_FUNDRAISER, data);
            Map<String, Object> map = (Map<String, Object>) JSON.parse(resp);
            if (Protocol.STATUS_SUCCESS.equals(map.get(Protocol.KEY_STATUS))) {
                Map<String, Object> d = (Map<String, Object>) map.get(Protocol.KEY_DATA);
                long target = ((Number) d.get("targetAmount")).longValue();
                long current = ((Number) d.get("currentAmount")).longValue();
                boolean completed = Boolean.TRUE.equals(d.get("completed"));

                frTitleLabel.setText("کمپین کتاب: " + bookId + " (" + (completed ? "تکمیل شده ✅" : "فعال ⏳") + ")");
                frProgressLabel.setText("مبلغ: " + current + " / " + target + " ریال");

                int pct = target > 0 ? (int) ((current * 100) / target) : 0;
                frProgressBar.setValue(pct);

                List<Object> donations = (List<Object>) d.get("donations");
                donationsListModel.clear();
                for (Object don : donations) {
                    Map<String, Object> dm = (Map<String, Object>) don;
                    java.util.Date date = new java.util.Date(((Number) dm.get("timestamp")).longValue());
                    java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat("yyyy/MM/dd HH:mm:ss");
                    String dateStr = sdf.format(date);
                    donationsListModel.addElement("<html><span style='font-family: Segoe UI, Tahoma; font-size: 13px; color: #E5E9F0;'>"
                            + "کاربر <b style='color: #88C0D0;'>" + dm.get("username") + "</b> : "
                            + "مبلغ <b style='color: #A3BE8C;'>" + dm.get("amount") + " ریال</b> "
                            + "<span style='color: #4C566A;'>|</span> "
                            + "<span style='color: #EBCB8B; font-size: 12px;'>زمان: " + dateStr + "</span>"
                            + "</span></html>");
                }
            }
        } catch (Exception e) {
            frTitleLabel.setText("خطا در بارگذاری کمپین: " + e.getMessage());
        }
    }

    private void processAuthResponse(String rawResponse, boolean isLogin) throws Exception {
        Object parsed = JSON.parse(rawResponse);
        if (parsed instanceof Map) {
            Map<String, Object> map = (Map<String, Object>) parsed;
            String status = (String) map.get(Protocol.KEY_STATUS);
            String message = (String) map.get(Protocol.KEY_MESSAGE);
            if (Protocol.STATUS_SUCCESS.equals(status)) {
                if (isLogin) {
                    Map<String, Object> data = (Map<String, Object>) map.get(Protocol.KEY_DATA);
                    sessionToken = (String) data.get("token");
                    currentUsername = (String) data.get("username");
                    JOptionPane.showMessageDialog(this, "خوش آمدید " + currentUsername + "!");
                    refreshDashboard();
                    cardLayout.show(mainContentPanel, "DASHBOARD");
                } else {
                    JOptionPane.showMessageDialog(this, "ثبت‌نام با موفقیت انجام شد. اکنون وارد شوید.");
                }
            } else {
                throw new Exception(message);
            }
        }
    }

    // Network Helpers
    private String sendTCPRequest(String command, Map<String, Object> data) throws Exception {
        Map<String, Object> req = new LinkedHashMap<>();
        req.put(Protocol.KEY_COMMAND, command);
        req.put(Protocol.KEY_TOKEN, sessionToken);
        req.put(Protocol.KEY_PAYLOAD, data);

        responseQueue.clear();
        tcpOut.println(JSON.stringify(req));

        String resp = responseQueue.poll(5, TimeUnit.SECONDS);
        if (resp == null) {
            throw new TimeoutException("پاسخی از سرور دریافت نشد (Timeout).");
        }
        return resp;
    }

    private String sendUDPQuery(String command, Map<String, Object> data) throws Exception {
        Map<String, Object> req = new LinkedHashMap<>();
        req.put(Protocol.KEY_COMMAND, command);
        req.put(Protocol.KEY_TOKEN, sessionToken);
        req.put(Protocol.KEY_PAYLOAD, data);

        byte[] reqBytes = JSON.stringify(req).getBytes("UTF-8");
        try (DatagramSocket udp = new DatagramSocket()) {
            udp.setSoTimeout(3000);
            InetAddress address = InetAddress.getByName(serverHost);
            DatagramPacket sendP = new DatagramPacket(reqBytes, reqBytes.length, address, Protocol.UDP_PORT);
            udp.send(sendP);

            byte[] buffer = new byte[65535];
            DatagramPacket recvP = new DatagramPacket(buffer, buffer.length);
            udp.receive(recvP);

            return new String(recvP.getData(), 0, recvP.getLength(), "UTF-8");
        } catch (SocketTimeoutException e) {
            throw new Exception("سرور پاسخگو نیست (UDP Timeout).");
        }
    }

    private static String sha256(String base) {
        try {
            java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(base.getBytes("UTF-8"));
            StringBuilder hexString = new StringBuilder();
            for (byte b : hash) {
                String hex = Integer.toHexString(0xff & b);
                if (hex.length() == 1) hexString.append('0');
                hexString.append(hex);
            }
            return hexString.toString();
        } catch (Exception ex) {
            throw new RuntimeException(ex);
        }
    }
}
