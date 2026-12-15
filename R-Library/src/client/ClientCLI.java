package client;

import shared.JSON;
import shared.Protocol;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

public class ClientCLI {
    private final String serverHost;
    private Socket tcpSocket;
    private PrintWriter tcpOut;
    private final BlockingQueue<String> responseQueue = new LinkedBlockingQueue<>();
    private ClientListener listener;
    private Thread listenerThread;

    private String sessionToken = null;
    private String currentUsername = null;
    private String activeClubId = null;
    private String activeClubName = null;

    public ClientCLI(String serverHost) {
        this.serverHost = serverHost;
    }

    public void start() {
        System.out.println("=== کتابخانه R-library (CLI Mode) ===");
        
        // Try connecting to Server TCP
        try {
            tcpSocket = new Socket(serverHost, Protocol.TCP_PORT);
            tcpOut = new PrintWriter(new OutputStreamWriter(tcpSocket.getOutputStream(), "UTF-8"), true);
            listener = new ClientListener(tcpSocket, responseQueue);
            
            listener.setNotificationHandler(new ClientListener.NotificationHandler() {
                @Override
                public void onNotification(String message) {
                    System.out.println("\n🔔 [اعلان سیستم]: " + message);
                    printPrompt();
                }

                @Override
                public void onConnectionLost() {
                    System.err.println("\n[خطا] ارتباط با سرور قطع شد. برنامه در حال بسته‌شدن است...");
                    System.exit(1);
                }
            });

            listenerThread = new Thread(listener, "ClientListenerThread");
            listenerThread.start();
            System.out.println("اتصال به سرور TCP برقرار شد.");
        } catch (IOException e) {
            System.err.println("خطا در اتصال به سرور: " + e.getMessage());
            System.out.println("لطفاً مطمئن شوید سرور فعال است.");
            return;
        }

        // Print list of commands at startup
        printHelp();

        // Command Loop
        try (BufferedReader consoleReader = new BufferedReader(new InputStreamReader(System.in))) {
            while (true) {
                printPrompt();
                String input = consoleReader.readLine();
                if (input == null) break;
                input = input.trim();
                if (input.isEmpty()) continue;

                if (input.equalsIgnoreCase("exit") || input.equalsIgnoreCase("quit")) {
                    break;
                }

                try {
                    processCommand(input);
                } catch (Exception e) {
                    System.out.println("❌ خطا در اجرای دستور: " + e.getMessage());
                }
            }
        } catch (IOException e) {
            System.err.println("Error reading terminal: " + e.getMessage());
        } finally {
            cleanup();
        }
    }

    private void printPrompt() {
        if (activeClubId != null) {
            System.out.print("[" + currentUsername + " @ " + activeClubName + "]> ");
        } else if (currentUsername != null) {
            System.out.print("[" + currentUsername + "]> ");
        } else {
            System.out.print("> ");
        }
    }

    private void printHelp() {
        System.out.println("\n--- لیست دستورات کلی ---");
        System.out.println("  register(username,password)");
        System.out.println("  login(username,password)");
        System.out.println("  logout");
        System.out.println("  charge_account(amount)");
        System.out.println("  show_balance");
        System.out.println("  list_market_books");
        System.out.println("  buy_book(bookID)");
        System.out.println("  submit_progress(bookID,page)");
        System.out.println("  list_not_read_library");
        System.out.println("  list_reading_library");
        System.out.println("  list_read_library");
        System.out.println("  create_club(clubName)");
        System.out.println("  list_clubs");
        System.out.println("  total_list_clubs");
        System.out.println("  join(clubID)");
        System.out.println("  accept_join_request(userID)");
        System.out.println("  deny_join_request(userID)");
        System.out.println("  lend(borrowerName,bookID) -- برای امانت دادن کتاب");
        System.out.println("  view_club(clubID) -- برای ورود به حالت باشگاه");
        System.out.println("\n--- دستورات حالت باشگاه (پس از اجرای view_club) ---");
        System.out.println("  list_club_members");
        System.out.println("  remove_member(userID)");
        System.out.println("  create_fundraiser(bookID)");
        System.out.println("  view_fundraiser_progress");
        System.out.println("  donate(amount)");
        System.out.println("  comment(text) -- ثبت نظر");
        System.out.println("  view_comments -- مشاهده نظرات");
        System.out.println("  back -- خروج از باشگاه به منوی اصلی");
        System.out.println("------------------------\n");
    }

    private void processCommand(String input) throws Exception {
        // Parse input: support either func(arg1,arg2) or space-separated command arg1 arg2
        String cmdName;
        List<String> args = new ArrayList<>();

        if (input.contains("(") && input.endsWith(")")) {
            int openParen = input.indexOf("(");
            cmdName = input.substring(0, openParen).trim();
            String innerArgs = input.substring(openParen + 1, input.length() - 1);
            if (!innerArgs.trim().isEmpty()) {
                // Split by commas, handling potential spaces
                String[] parts = innerArgs.split(",");
                for (String p : parts) {
                    args.add(p.trim());
                }
            }
        } else {
            String[] parts = input.split("\\s+");
            cmdName = parts[0];
            for (int i = 1; i < parts.length; i++) {
                args.add(parts[i]);
            }
        }

        cmdName = cmdName.toLowerCase();

        // 1. Local/Immediate commands
        if (cmdName.equals("help")) {
            printHelp();
            return;
        }

        if (cmdName.equals("back")) {
            if (activeClubId == null) {
                System.out.println("شما در حال حاضر در حالت باشگاه نیستید.");
            } else {
                activeClubId = null;
                activeClubName = null;
                System.out.println("از باشگاه خارج شدید.");
            }
            return;
        }

        // 2. Map command names to Protocol commands and identify TCP/UDP
        boolean isTCP = true;
        String protoCmd = cmdName;
        Map<String, Object> data = new LinkedHashMap<>();

        switch (cmdName) {
            case "register":
                protoCmd = Protocol.CMD_REGISTER;
                if (args.size() < 2) throw new Exception("قالب درست: register(username,password)");
                data.put("username", args.get(0));
                data.put("password", sha256(args.get(1))); // Hash before sending
                break;

            case "login":
                protoCmd = Protocol.CMD_LOGIN;
                if (args.size() < 2) throw new Exception("قالب درست: login(username,password)");
                data.put("username", args.get(0));
                data.put("password", sha256(args.get(1))); // Hash before sending
                break;

            case "logout":
                protoCmd = Protocol.CMD_LOGOUT;
                break;

            case "create_club":
                protoCmd = Protocol.CMD_CREATE_CLUB;
                if (args.size() < 1) throw new Exception("قالب درست: create_club(name)");
                data.put("name", args.get(0));
                break;

            case "list_clubs":
                protoCmd = Protocol.CMD_LIST_CLUBS;
                isTCP = false; // UDP
                break;

            case "total_list_clubs":
                protoCmd = Protocol.CMD_TOTAL_LIST_CLUBS;
                isTCP = false; // UDP
                break;

            case "join":
                protoCmd = Protocol.CMD_JOIN;
                if (args.size() < 1) throw new Exception("قالب درست: join(clubID)");
                data.put("clubId", args.get(0));
                break;

            case "accept_join_request":
                protoCmd = Protocol.CMD_ACCEPT_JOIN;
                if (args.size() < 1) throw new Exception("قالب درست: accept_join_request(userID)");
                if (activeClubId == null) throw new Exception("برای انجام این دستور ابتدا باید با دستور view_club وارد باشگاه شوید.");
                data.put("clubId", activeClubId);
                data.put("userId", args.get(0));
                break;

            case "deny_join_request":
                protoCmd = Protocol.CMD_DENY_JOIN;
                if (args.size() < 1) throw new Exception("قالب درست: deny_join_request(userID)");
                if (activeClubId == null) throw new Exception("برای انجام این دستور ابتدا باید با دستور view_club وارد باشگاه شوید.");
                data.put("clubId", activeClubId);
                data.put("userId", args.get(0));
                break;

            case "charge_account":
                protoCmd = Protocol.CMD_CHARGE;
                if (args.size() < 1) throw new Exception("قالب درست: charge_account(amount)");
                data.put("amount", Long.parseLong(args.get(0)));
                break;

            case "show_balance":
                protoCmd = Protocol.CMD_SHOW_BALANCE;
                isTCP = false; // UDP
                break;

            case "list_market_books":
                protoCmd = Protocol.CMD_MARKET_BOOKS;
                isTCP = false; // UDP
                break;

            case "buy_book":
                protoCmd = Protocol.CMD_BUY_BOOK;
                if (args.size() < 1) throw new Exception("قالب درست: buy_book(bookID)");
                data.put("bookId", args.get(0));
                break;

            case "submit_progress":
                protoCmd = Protocol.CMD_SUBMIT_PROGRESS;
                if (args.size() < 2) throw new Exception("قالب درست: submit_progress(bookID,page)");
                data.put("bookId", args.get(0));
                data.put("page", Integer.parseInt(args.get(1)));
                break;

            case "list_not_read_library":
                protoCmd = Protocol.CMD_LIST_NOT_READ;
                isTCP = false; // UDP
                break;

            case "list_reading_library":
                protoCmd = Protocol.CMD_LIST_READING;
                isTCP = false; // UDP
                break;

            case "list_read_library":
                protoCmd = Protocol.CMD_LIST_READ;
                isTCP = false; // UDP
                break;

            case "view_club":
                protoCmd = Protocol.CMD_VIEW_CLUB;
                if (args.size() < 1) throw new Exception("قالب درست: view_club(clubID)");
                data.put("clubId", args.get(0));
                break;

            // Club Mode Commands
            case "list_club_members":
                protoCmd = Protocol.CMD_CLUB_MEMBERS;
                if (activeClubId == null) throw new Exception("برای انجام این دستور ابتدا باید با دستور view_club وارد باشگاه شوید.");
                data.put("clubId", activeClubId);
                break;

            case "remove_member":
                protoCmd = Protocol.CMD_REMOVE_MEMBER;
                if (args.size() < 1) throw new Exception("قالب درست: remove_member(userID)");
                if (activeClubId == null) throw new Exception("برای انجام این دستور ابتدا باید با دستور view_club وارد باشگاه شوید.");
                data.put("clubId", activeClubId);
                data.put("userId", args.get(0));
                break;

            case "create_fundraiser":
                protoCmd = Protocol.CMD_CREATE_FUNDRAISER;
                if (args.size() < 1) throw new Exception("قالب درست: create_fundraiser(bookID)");
                if (activeClubId == null) throw new Exception("برای انجام این دستور ابتدا باید با دستور view_club وارد باشگاه شوید.");
                data.put("clubId", activeClubId);
                data.put("bookId", args.get(0));
                break;

            case "view_fundraiser_progress":
                protoCmd = Protocol.CMD_VIEW_FUNDRAISER;
                if (activeClubId == null) throw new Exception("برای انجام این دستور ابتدا باید با دستور view_club وارد باشگاه شوید.");
                if (args.size() < 1) throw new Exception("قالب درست: view_fundraiser_progress(bookID)");
                data.put("clubId", activeClubId);
                data.put("bookId", args.get(0));
                isTCP = false; // UDP
                break;

            case "donate":
                protoCmd = Protocol.CMD_DONATE;
                if (args.size() < 2) throw new Exception("قالب درست: donate(bookID,amount)");
                if (activeClubId == null) throw new Exception("برای انجام این دستور ابتدا باید با دستور view_club وارد باشگاه شوید.");
                data.put("clubId", activeClubId);
                data.put("bookId", args.get(0));
                data.put("amount", Long.parseLong(args.get(1)));
                break;

            case "comment":
                protoCmd = Protocol.CMD_ADD_COMMENT;
                if (args.size() < 1) throw new Exception("قالب درست: comment(text)");
                if (activeClubId == null) throw new Exception("برای انجام این دستور ابتدا باید با دستور view_club وارد باشگاه شوید.");
                data.put("clubId", activeClubId);
                data.put("text", args.get(0));
                break;

            case "view_comments":
                protoCmd = Protocol.CMD_VIEW_COMMENTS;
                if (activeClubId == null) throw new Exception("برای انجام این دستور ابتدا باید با دستور view_club وارد باشگاه شوید.");
                data.put("clubId", activeClubId);
                isTCP = false; // UDP
                break;

            case "lend":
                protoCmd = Protocol.CMD_LEND_BOOK;
                if (args.size() < 2) throw new Exception("قالب درست: lend(borrowerUsername,bookID)");
                data.put("borrower", args.get(0));
                data.put("bookId", args.get(1));
                break;

            default:
                throw new Exception("دستور نامعتبر. برای راهنمایی دستور help را وارد کنید.");
        }

        // Send request
        String rawResponse;
        if (isTCP) {
            rawResponse = sendTCPRequest(protoCmd, data);
        } else {
            rawResponse = sendUDPQuery(protoCmd, data);
        }

        // Process response
        processResponse(cmdName, rawResponse);
    }

    private String sendTCPRequest(String command, Map<String, Object> data) throws Exception {
        Map<String, Object> requestMap = new LinkedHashMap<>();
        requestMap.put(Protocol.KEY_COMMAND, command);
        requestMap.put(Protocol.KEY_TOKEN, sessionToken);
        requestMap.put(Protocol.KEY_PAYLOAD, data);

        String rawJson = JSON.stringify(requestMap);
        responseQueue.clear(); // Clear old responses before sending
        tcpOut.println(rawJson);

        // Wait for response in queue
        String response = responseQueue.poll(5, TimeUnit.SECONDS);
        if (response == null) {
            throw new TimeoutException("پاسخی از سرور دریافت نشد (Timeout).");
        }
        return response;
    }

    private String sendUDPQuery(String command, Map<String, Object> data) throws Exception {
        Map<String, Object> requestMap = new LinkedHashMap<>();
        requestMap.put(Protocol.KEY_COMMAND, command);
        requestMap.put(Protocol.KEY_TOKEN, sessionToken);
        requestMap.put(Protocol.KEY_PAYLOAD, data);

        String rawJson = JSON.stringify(requestMap);
        byte[] reqBytes = rawJson.getBytes("UTF-8");

        try (DatagramSocket udpSocket = new DatagramSocket()) {
            udpSocket.setSoTimeout(3000); // 3 seconds timeout
            InetAddress address = InetAddress.getByName(serverHost);
            DatagramPacket sendPacket = new DatagramPacket(reqBytes, reqBytes.length, address, Protocol.UDP_PORT);
            udpSocket.send(sendPacket);

            byte[] buffer = new byte[65535];
            DatagramPacket receivePacket = new DatagramPacket(buffer, buffer.length);
            udpSocket.receive(receivePacket);

            return new String(receivePacket.getData(), 0, receivePacket.getLength(), "UTF-8");
        } catch (SocketTimeoutException e) {
            throw new Exception("سرور پاسخگو نیست (UDP Timeout).");
        }
    }

    @SuppressWarnings("unchecked")
    private void processResponse(String cmdName, String rawResponse) throws Exception {
        Object parsed = JSON.parse(rawResponse);
        if (!(parsed instanceof Map)) {
            System.out.println("❌ پاسخ غیرمنتظره از سرور: " + rawResponse);
            return;
        }

        Map<String, Object> map = (Map<String, Object>) parsed;
        String status = (String) map.get(Protocol.KEY_STATUS);
        String message = (String) map.get(Protocol.KEY_MESSAGE);
        Map<String, Object> respData = (Map<String, Object>) map.get(Protocol.KEY_DATA);

        if (Protocol.STATUS_ERROR.equals(status)) {
            System.out.println("❌ خطا: " + message);
            return;
        }

        if (Protocol.STATUS_UNAUTHORIZED.equals(status)) {
            System.out.println("⚠️ اهراز هویت ناموفق: " + message);
            sessionToken = null;
            currentUsername = null;
            activeClubId = null;
            activeClubName = null;
            return;
        }

        // Success responses formatting
        System.out.println("✅ " + message);

        if (cmdName.equals("login") && respData != null) {
            sessionToken = (String) respData.get("token");
            currentUsername = (String) respData.get("username");
        } else if (cmdName.equals("logout")) {
            sessionToken = null;
            currentUsername = null;
            activeClubId = null;
            activeClubName = null;
        } else if (cmdName.equals("view_club") && respData != null) {
            activeClubId = (String) respData.get("id");
            activeClubName = (String) respData.get("name");
            System.out.println("--- وارد باشگاه '" + activeClubName + "' شدید (شناسه: " + activeClubId + ") ---");
        } else if (cmdName.equals("list_market_books") && respData != null) {
            List<Object> books = (List<Object>) respData.get("books");
            System.out.println("\n=========================== بازار کتاب ===========================");
            System.out.printf("%-6s | %-20s | %-15s | %-8s | %-12s | %-12s\n", "شناسه", "عنوان", "نویسنده", "صفحات", "ژانر", "قیمت (ریال)");
            System.out.println("------------------------------------------------------------------");
            for (Object b : books) {
                Map<String, Object> bm = (Map<String, Object>) b;
                System.out.printf("%-6s | %-20s | %-15s | %-8s | %-12s | %-12s\n",
                        bm.get("id"), bm.get("title"), bm.get("author"), bm.get("totalPages"), bm.get("genre"), bm.get("price"));
            }
            System.out.println("==================================================================\n");
        } else if (cmdName.equals("show_balance") && respData != null) {
            System.out.println("💰 موجودی حساب شما: " + respData.get("balance") + " ریال");
        } else if (cmdName.equals("charge_account") && respData != null) {
            System.out.println("💰 موجودی جدید حساب شما: " + respData.get("balance") + " ریال");
        } else if (cmdName.startsWith("list_") && cmdName.endsWith("_library") && respData != null) {
            List<Object> libBooks = (List<Object>) respData.get("books");
            System.out.println("\n=========================== کتابخانه ===========================");
            System.out.printf("%-6s | %-25s | %-15s | %-15s | %-15s\n", "شناسه", "عنوان", "نویسنده", "پیشرفت مطالعه", "وضعیت امانت");
            System.out.println("-----------------------------------------------------------------");
            for (Object b : libBooks) {
                Map<String, Object> bm = (Map<String, Object>) b;
                String progress = bm.get("currentPage") + " / " + bm.get("totalPages");
                
                String lendState = "شخصی";
                if (Boolean.TRUE.equals(bm.get("locked"))) {
                    lendState = "امانت داده شده به " + bm.get("lentTo");
                } else if (bm.get("borrowedFrom") != null) {
                    lendState = "امانتی از " + bm.get("borrowedFrom");
                }

                System.out.printf("%-6s | %-25s | %-15s | %-15s | %-15s\n",
                        bm.get("id"), bm.get("title"), bm.get("author"), progress, lendState);
            }
            System.out.println("=================================================================\n");
        } else if (cmdName.equals("total_list_clubs") && respData != null) {
            List<Object> clubs = (List<Object>) respData.get("clubs");
            System.out.println("\n=== لیست تمام باشگاه‌های سیستم ===");
            for (Object c : clubs) {
                Map<String, Object> cm = (Map<String, Object>) c;
                System.out.println("📍 [" + cm.get("id") + "] " + cm.get("name"));
            }
            System.out.println("===============================\n");
        } else if (cmdName.equals("list_clubs") && respData != null) {
            List<Object> clubs = (List<Object>) respData.get("clubs");
            System.out.println("\n=== باشگاه‌های عضو شما ===");
            for (Object c : clubs) {
                Map<String, Object> cm = (Map<String, Object>) c;
                System.out.println("📍 [" + cm.get("id") + "] " + cm.get("name"));
            }
            System.out.println("==========================\n");
        } else if (cmdName.equals("list_club_members") && respData != null) {
            List<Object> members = (List<Object>) respData.get("members");
            String owner = (String) respData.get("ownerUsername");
            System.out.println("\n=== لیست اعضای باشگاه ===");
            for (Object m : members) {
                String u = (String) m;
                if (u.equals(owner)) {
                    System.out.println("👑 " + u + " (مالک باشگاه)");
                } else {
                    System.out.println("👤 " + u);
                }
            }
            System.out.println("========================\n");
        } else if (cmdName.equals("view_fundraiser_progress") && respData != null) {
            System.out.println("\n================= وضعیت کمپین جمع‌آوری مالی =================");
            System.out.println("كتاب شناسه: " + respData.get("bookId"));
            System.out.println("مبلغ جمع‌آوری شده: " + respData.get("currentAmount") + " / " + respData.get("targetAmount") + " ریال");
            System.out.println("وضعیت تکمیل: " + (Boolean.TRUE.equals(respData.get("completed")) ? "تکمیل شده ✅" : "فعال ⏳"));
            System.out.println("--- تاریخچه دونیت اعضا ---");
            List<Object> donations = (List<Object>) respData.get("donations");
            if (donations.isEmpty()) {
                System.out.println("تاکنون دونیتی انجام نشده است.");
            } else {
                for (Object d : donations) {
                    Map<String, Object> dm = (Map<String, Object>) d;
                    java.util.Date date = new java.util.Date(((Number) dm.get("timestamp")).longValue());
                    System.out.println("  👤 " + dm.get("username") + " | مبلغ: " + dm.get("amount") + " ریال | زمان: " + date);
                }
            }
            System.out.println("============================================================\n");
        } else if (cmdName.equals("view_comments") && respData != null) {
            List<Object> comments = (List<Object>) respData.get("comments");
            System.out.println("\n=== بخش نظرات باشگاه ===");
            if (comments.isEmpty()) {
                System.out.println("نظری وجود ندارد. شما اولین نظر را ثبت کنید!");
            } else {
                for (Object c : comments) {
                    Map<String, Object> cm = (Map<String, Object>) c;
                    java.util.Date date = new java.util.Date(((Number) cm.get("timestamp")).longValue());
                    System.out.println("👤 " + cm.get("username") + " (" + date + "):");
                    System.out.println("   💬 " + cm.get("text"));
                    System.out.println("----------------------------------------");
                }
            }
            System.out.println("========================\n");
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

    private void cleanup() {
        if (listener != null) listener.stop();
        if (listenerThread != null) listenerThread.interrupt();
        try {
            if (tcpSocket != null && !tcpSocket.isClosed()) {
                tcpSocket.close();
            }
        } catch (IOException e) {
            // Ignore
        }
    }
}
