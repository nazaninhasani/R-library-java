package server;

import shared.JSON;
import shared.Model;
import shared.Protocol;
import java.io.IOException;
import java.net.*;
import java.util.*;

public class ServerUDP implements Runnable {
    private final int port;
    private final DatabaseManager dbManager;
    private final SessionManager sessionManager;
    private DatagramSocket socket;
    private boolean running = true;

    public ServerUDP(int port, DatabaseManager dbManager, SessionManager sessionManager) {
        this.port = port;
        this.dbManager = dbManager;
        this.sessionManager = sessionManager;
    }

    @Override
    public void run() {
        try {
            socket = new DatagramSocket(port);
            System.out.println("UDP Server listening on port " + port);
            byte[] buffer = new byte[65535]; // Maximum UDP packet size

            while (running) {
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                socket.receive(packet);

                String rawRequest = new String(packet.getData(), 0, packet.getLength(), "UTF-8");
                InetAddress clientAddress = packet.getAddress();
                int clientPort = packet.getPort();

                // Process request in a new thread to prevent blocking the receive loop
                new Thread(() -> {
                    String response = handleQuery(rawRequest);
                    try {
                        byte[] respBytes = response.getBytes("UTF-8");
                        DatagramPacket respPacket = new DatagramPacket(respBytes, respBytes.length, clientAddress, clientPort);
                        socket.send(respPacket);
                    } catch (IOException e) {
                        System.err.println("Failed to send UDP response: " + e.getMessage());
                    }
                }).start();
            }
        } catch (IOException e) {
            if (running) {
                System.err.println("UDP Server Error: " + e.getMessage());
            }
        }
    }

    public void stop() {
        running = false;
        if (socket != null && !socket.isClosed()) {
            socket.close();
        }
    }

    @SuppressWarnings("unchecked")
    private String handleQuery(String rawRequest) {
        Map<String, Object> reqMap;
        try {
            Object parsed = JSON.parse(rawRequest);
            if (!(parsed instanceof Map)) {
                return makeErrorResponse("درخواست نامعتبر است (باید فرمت JSON باشد).");
            }
            reqMap = (Map<String, Object>) parsed;
        } catch (Exception e) {
            return makeErrorResponse("خطا در تجزیه JSON: " + e.getMessage());
        }

        String command = (String) reqMap.get(Protocol.KEY_COMMAND);
        String token = (String) reqMap.get(Protocol.KEY_TOKEN);
        Map<String, Object> data = (Map<String, Object>) reqMap.get(Protocol.KEY_PAYLOAD);
        if (data == null) {
            data = (Map<String, Object>) reqMap.get(Protocol.KEY_DATA);
        }

        if (command == null) {
            return makeErrorResponse("دستور مشخص نشده است.");
        }

        // Bypass auth for market list (anyone can see it before login if needed, or check token)
        boolean isAuthRequired = !command.equals(Protocol.CMD_MARKET_BOOKS);
        String username = null;

        if (isAuthRequired) {
            if (token == null || token.isEmpty()) {
                return makeUnauthorizedResponse("توکن ارسال نشده است.");
            }
            username = sessionManager.getUsername(token);
            if (username == null) {
                return makeUnauthorizedResponse("توکن نامعتبر یا منقضی شده است.");
            }
        }

        try {
            switch (command) {
                case Protocol.CMD_MARKET_BOOKS:
                    return handleMarketBooks();
                case Protocol.CMD_SHOW_BALANCE:
                    return handleShowBalance(username);
                case Protocol.CMD_TOTAL_LIST_CLUBS:
                    return handleTotalListClubs();
                case Protocol.CMD_LIST_CLUBS:
                    return handleListUserClubs(username);
                case Protocol.CMD_LIST_NOT_READ:
                    return handleListLibrary(username, "NOT_READ");
                case Protocol.CMD_LIST_READING:
                    return handleListLibrary(username, "READING");
                case Protocol.CMD_LIST_READ:
                    return handleListLibrary(username, "READ");
                case Protocol.CMD_VIEW_FUNDRAISER:
                    return handleViewFundraiserProgress(username, data);
                case Protocol.CMD_VIEW_COMMENTS:
                    return handleViewComments(username, data);
                default:
                    return makeErrorResponse("دستور ناشناخته یا غیرمجاز در پروتکل UDP: " + command);
            }
        } catch (Exception e) {
            return makeErrorResponse(e.getMessage());
        }
    }

    private String handleMarketBooks() {
        List<Model.Book> books = dbManager.getBooksList();
        List<Map<String, Object>> booksData = new ArrayList<>();
        for (Model.Book b : books) {
            booksData.add(b.toMap());
        }
        Map<String, Object> respData = new LinkedHashMap<>();
        respData.put("books", booksData);
        return makeSuccessResponse("لیست کتاب‌های بازار:", respData);
    }

    private String handleShowBalance(String username) throws Exception {
        Object lock = dbManager.getStateLock();
        synchronized (lock) {
            Model.User user = dbManager.getUser(username);
            if (user == null) throw new Exception("کاربر یافت نشد.");
            Map<String, Object> respData = new LinkedHashMap<>();
            respData.put("balance", user.balance);
            return makeSuccessResponse("موجودی شما:", respData);
        }
    }

    private String handleTotalListClubs() {
        List<Model.BookClub> clubs = dbManager.getClubsList();
        List<Map<String, Object>> clubsData = new ArrayList<>();
        for (Model.BookClub c : clubs) {
            clubsData.add(c.toMap());
        }
        Map<String, Object> respData = new LinkedHashMap<>();
        respData.put("clubs", clubsData);
        return makeSuccessResponse("لیست تمام باشگاه‌ها:", respData);
    }

    private String handleListUserClubs(String username) {
        List<Model.BookClub> clubs = dbManager.getClubsList();
        List<Map<String, Object>> userClubs = new ArrayList<>();
        for (Model.BookClub c : clubs) {
            if (c.members.contains(username)) {
                userClubs.add(c.toMap());
            }
        }
        Map<String, Object> respData = new LinkedHashMap<>();
        respData.put("clubs", userClubs);
        return makeSuccessResponse("باشگاه‌های شما:", respData);
    }

    private String handleListLibrary(String username, String status) throws Exception {
        Object lock = dbManager.getStateLock();
        synchronized (lock) {
            Model.User user = dbManager.getUser(username);
            if (user == null) throw new Exception("کاربر یافت نشد.");

            List<Map<String, Object>> libBooks = new ArrayList<>();
            for (Model.LibraryBookState state : user.library.values()) {
                if (state.status.equals(status)) {
                    Model.Book book = dbManager.getBook(state.bookId);
                    if (book != null) {
                        Map<String, Object> item = new LinkedHashMap<>();
                        item.put("id", book.id);
                        item.put("title", book.title);
                        item.put("author", book.author);
                        item.put("totalPages", book.totalPages);
                        item.put("currentPage", state.currentPage);
                        item.put("locked", state.locked);
                        item.put("lentTo", state.lentTo);
                        item.put("borrowedFrom", state.borrowedFrom);
                        libBooks.add(item);
                    }
                }
            }

            Map<String, Object> respData = new LinkedHashMap<>();
            respData.put("books", libBooks);
            return makeSuccessResponse("لیست کتابخانه:", respData);
        }
    }

    private String handleViewFundraiserProgress(String username, Map<String, Object> data) throws Exception {
        if (data == null) throw new Exception("اطلاعات ناقص است.");
        String clubId = (String) data.get("clubId");
        String bookId = (String) data.get("bookId");

        Object lock = dbManager.getStateLock();
        synchronized (lock) {
            Model.BookClub club = dbManager.getClub(clubId);
            if (club == null) throw new Exception("باشگاه یافت نشد.");
            if (!club.members.contains(username)) {
                throw new Exception("شما عضو این باشگاه نیستید.");
            }

            Model.Fundraiser fr = dbManager.getFundraiser(clubId, bookId);
            if (fr == null) {
                throw new Exception("کمپینی برای این کتاب در این باشگاه فعال نیست.");
            }

            return makeSuccessResponse("وضعیت کمپین:", fr.toMap());
        }
    }

    private String handleViewComments(String username, Map<String, Object> data) throws Exception {
        if (data == null) throw new Exception("شناسه باشگاه الزامی است.");
        String clubId = (String) data.get("clubId");

        Object lock = dbManager.getStateLock();
        synchronized (lock) {
            Model.BookClub club = dbManager.getClub(clubId);
            if (club == null) throw new Exception("باشگاه یافت نشد.");
            if (!club.members.contains(username)) {
                throw new Exception("شما عضو این باشگاه نیستید.");
            }

            List<Map<String, Object>> comments = dbManager.getComments(clubId);
            Map<String, Object> respData = new LinkedHashMap<>();
            respData.put("comments", comments);
            return makeSuccessResponse("نظرات باشگاه:", respData);
        }
    }

    // Response formatting helpers
    private String makeSuccessResponse(String message, Map<String, Object> data) {
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put(Protocol.KEY_STATUS, Protocol.STATUS_SUCCESS);
        resp.put(Protocol.KEY_MESSAGE, message);
        if (data != null) {
            resp.put(Protocol.KEY_DATA, data);
        }
        return JSON.stringify(resp);
    }

    private String makeErrorResponse(String message) {
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put(Protocol.KEY_STATUS, Protocol.STATUS_ERROR);
        resp.put(Protocol.KEY_MESSAGE, message);
        return JSON.stringify(resp);
    }

    private String makeUnauthorizedResponse(String message) {
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put(Protocol.KEY_STATUS, Protocol.STATUS_UNAUTHORIZED);
        resp.put(Protocol.KEY_MESSAGE, message);
        return JSON.stringify(resp);
    }
}
