package server;

import shared.JSON;
import shared.Model;
import shared.Protocol;
import java.io.*;
import java.net.*;
import java.util.*;

public class ServerTCP implements Runnable {
    private final int port;
    private final DatabaseManager dbManager;
    private final SessionManager sessionManager;
    private final FundraiserService fundraiserService;
    private final LendService lendService;
    private ServerSocket serverSocket;
    private boolean running = true;

    public ServerTCP(int port, DatabaseManager dbManager, SessionManager sessionManager, 
                     FundraiserService fundraiserService, LendService lendService) {
        this.port = port;
        this.dbManager = dbManager;
        this.sessionManager = sessionManager;
        this.fundraiserService = fundraiserService;
        this.lendService = lendService;
    }

    @Override
    public void run() {
        try {
            serverSocket = new ServerSocket(port);
            System.out.println("TCP Server listening on port " + port);
            while (running) {
                Socket socket = serverSocket.accept();
                new Thread(new ClientHandler(socket)).start();
            }
        } catch (IOException e) {
            if (running) {
                System.err.println("TCP Server Error: " + e.getMessage());
            }
        }
    }

    public void stop() {
        running = false;
        if (serverSocket != null && !serverSocket.isClosed()) {
            try {
                serverSocket.close();
            } catch (IOException e) {
                // Ignore
            }
        }
    }

    private class ClientHandler implements Runnable {
        private final Socket socket;
        private String loggedInUser = null;

        public ClientHandler(Socket socket) {
            this.socket = socket;
        }

        @Override
        public void run() {
            try (BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), "UTF-8"));
                 OutputStream out = socket.getOutputStream()) {

                String line;
                while ((line = in.readLine()) != null) {
                    String response = handleRequest(line);
                    out.write((response + "\n").getBytes("UTF-8"));
                    out.flush();
                }
            } catch (IOException e) {
                // Connection closed or lost
            } finally {
                cleanup();
            }
        }

        private void cleanup() {
            if (loggedInUser != null) {
                System.out.println("User '" + loggedInUser + "' disconnected.");
                sessionManager.removeSocket(loggedInUser);
            }
            try {
                socket.close();
            } catch (IOException e) {
                // Ignore
            }
        }

        @SuppressWarnings("unchecked")
        private String handleRequest(String rawRequest) {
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

            // Authentication bypass for register/login
            boolean isAuthRequired = !command.equals(Protocol.CMD_REGISTER) && !command.equals(Protocol.CMD_LOGIN);
            String username = null;

            if (isAuthRequired) {
                if (token == null || token.isEmpty()) {
                    return makeUnauthorizedResponse("توکن اهراز هویت ارسال نشده است.");
                }
                username = sessionManager.getUsername(token);
                if (username == null) {
                    return makeUnauthorizedResponse("توکن نامعتبر یا منقضی شده است.");
                }
                // Bind socket for push notifications if not already registered
                sessionManager.registerSocket(username, socket);
                this.loggedInUser = username;
            }

            try {
                switch (command) {
                    case Protocol.CMD_REGISTER:
                        return handleRegister(data);
                    case Protocol.CMD_LOGIN:
                        return handleLogin(data);
                    case Protocol.CMD_LOGOUT:
                        return handleLogout(token);
                    case Protocol.CMD_CREATE_CLUB:
                        return handleCreateClub(username, data);
                    case Protocol.CMD_JOIN:
                        return handleJoinClub(username, data);
                    case Protocol.CMD_ACCEPT_JOIN:
                        return handleAcceptJoin(username, data);
                    case Protocol.CMD_DENY_JOIN:
                        return handleDenyJoin(username, data);
                    case Protocol.CMD_CHARGE:
                        return handleCharge(username, data);
                    case Protocol.CMD_BUY_BOOK:
                        return handleBuyBook(username, data);
                    case Protocol.CMD_SUBMIT_PROGRESS:
                        return handleSubmitProgress(username, data);
                    case Protocol.CMD_VIEW_CLUB:
                        return handleViewClub(username, data);
                    case Protocol.CMD_CLUB_MEMBERS:
                        return handleClubMembers(username, data);
                    case Protocol.CMD_REMOVE_MEMBER:
                        return handleRemoveMember(username, data);
                    case Protocol.CMD_CREATE_FUNDRAISER:
                        return handleCreateFundraiser(username, data);
                    case Protocol.CMD_DONATE:
                        return handleDonate(username, data);
                    case Protocol.CMD_ADD_COMMENT:
                        return handleAddComment(username, data);
                    case Protocol.CMD_LEND_BOOK:
                        return handleLendBook(username, data);
                    default:
                        return makeErrorResponse("دستور ناشناخته: " + command);
                }
            } catch (Exception e) {
                return makeErrorResponse(e.getMessage());
            }
        }

        private String handleRegister(Map<String, Object> data) throws Exception {
            if (data == null) throw new Exception("داده ارسالی خالی است.");
            String username = (String) data.get("username");
            String passwordHash = (String) data.get("password");
            String salt = (String) data.get("salt"); // Client can send generated salt

            if (username == null || username.trim().isEmpty()) {
                throw new Exception("نام کاربری الزامی است.");
            }
            if (passwordHash == null || passwordHash.trim().isEmpty()) {
                throw new Exception("رمز عبور الزامی است.");
            }

            username = username.trim();
            Object lock = dbManager.getStateLock();
            synchronized (lock) {
                if (dbManager.getUser(username) != null) {
                    throw new Exception("نام کاربری تکراری است.");
                }
                dbManager.registerUser(username, passwordHash, salt != null ? salt : "");
                dbManager.saveBackup(); // Persist immediately
            }
            return makeSuccessResponse("ثبت‌نام با موفقیت انجام شد.", null);
        }

        private String handleLogin(Map<String, Object> data) throws Exception {
            if (data == null) throw new Exception("داده ارسالی خالی است.");
            String username = (String) data.get("username");
            String passwordHash = (String) data.get("password");

            if (username == null || passwordHash == null) {
                throw new Exception("نام کاربری و رمز عبور الزامی است.");
            }

            username = username.trim();
            Model.User user = dbManager.getUser(username);
            if (user == null || !user.passwordHash.equals(passwordHash)) {
                throw new Exception("نام کاربری یا رمز عبور اشتباه است.");
            }

            String token = sessionManager.createSession(username);
            sessionManager.registerSocket(username, socket);
            this.loggedInUser = username;

            Map<String, Object> respData = new LinkedHashMap<>();
            respData.put("token", token);
            respData.put("username", username);

            return makeSuccessResponse("ورود با موفقیت انجام شد.", respData);
        }

        private String handleLogout(String token) {
            sessionManager.invalidateSession(token);
            this.loggedInUser = null;
            return makeSuccessResponse("با موفقیت خارج شدید.", null);
        }

        private String handleCreateClub(String username, Map<String, Object> data) throws Exception {
            if (data == null) throw new Exception("نام باشگاه الزامی است.");
            String name = (String) data.get("name");
            if (name == null || name.trim().isEmpty()) {
                throw new Exception("نام باشگاه الزامی است.");
            }
            name = name.trim();

            Object lock = dbManager.getStateLock();
            synchronized (lock) {
                // Generate short unique club ID
                String id = "c" + String.format("%03d", dbManager.getClubsList().size() + 1);
                Model.BookClub club = new Model.BookClub(id, name, username);
                dbManager.addClub(club);
                dbManager.saveBackup();

                Map<String, Object> respData = new LinkedHashMap<>();
                respData.put("clubId", id);
                return makeSuccessResponse("باشگاه کتابخوانی با موفقیت ایجاد شد.", respData);
            }
        }

        private String handleJoinClub(String username, Map<String, Object> data) throws Exception {
            if (data == null) throw new Exception("شناسه باشگاه الزامی است.");
            String clubId = (String) data.get("clubId");

            Object lock = dbManager.getStateLock();
            synchronized (lock) {
                Model.BookClub club = dbManager.getClub(clubId);
                if (club == null) {
                    throw new Exception("باشگاه یافت نشد.");
                }
                if (club.members.contains(username)) {
                    throw new Exception("شما قبلاً عضو این باشگاه شده‌اید.");
                }
                if (club.pendingRequests.contains(username)) {
                    throw new Exception("درخواست عضویت شما قبلاً ارسال شده و در انتظار تأیید است.");
                }

                club.pendingRequests.add(username);
                dbManager.saveBackup();

                // Real-time notification to club owner
                sessionManager.pushNotification(club.ownerUsername, 
                    "کاربر '" + username + "' درخواست عضویت در باشگاه '" + club.name + "' (شناسه: " + club.id + ") را داده است.");
            }
            return makeSuccessResponse("درخواست عضویت شما با موفقیت ارسال شد.", null);
        }

        private String handleAcceptJoin(String owner, Map<String, Object> data) throws Exception {
            if (data == null) throw new Exception("داده نامعتبر است.");
            String clubId = (String) data.get("clubId");
            String requester = (String) data.get("userId");

            Object lock = dbManager.getStateLock();
            synchronized (lock) {
                Model.BookClub club = dbManager.getClub(clubId);
                if (club == null) throw new Exception("باشگاه یافت نشد.");
                if (!club.ownerUsername.equals(owner)) {
                    throw new Exception("فقط مالک باشگاه می‌تواند درخواست‌ها را تأیید کند.");
                }
                if (!club.pendingRequests.contains(requester)) {
                    throw new Exception("درخواست عضویتی برای این کاربر وجود ندارد.");
                }

                club.pendingRequests.remove(requester);
                club.members.add(requester);
                dbManager.saveBackup();

                // Notify requester
                sessionManager.pushNotification(requester, "درخواست عضویت شما در باشگاه '" + club.name + "' تأیید شد.");
                // Update fundraiser calculations if there is an active fundraiser
                updateActiveFundraisersTarget(club, requester);
            }
            return makeSuccessResponse("درخواست عضویت کاربر تأیید شد.", null);
        }

        private String handleDenyJoin(String owner, Map<String, Object> data) throws Exception {
            if (data == null) throw new Exception("داده نامعتبر است.");
            String clubId = (String) data.get("clubId");
            String requester = (String) data.get("userId");

            Object lock = dbManager.getStateLock();
            synchronized (lock) {
                Model.BookClub club = dbManager.getClub(clubId);
                if (club == null) throw new Exception("باشگاه یافت نشد.");
                if (!club.ownerUsername.equals(owner)) {
                    throw new Exception("فقط مالک باشگاه می‌تواند درخواست‌ها را رد کند.");
                }
                if (!club.pendingRequests.contains(requester)) {
                    throw new Exception("درخواست عضویتی برای این کاربر وجود ندارد.");
                }

                club.pendingRequests.remove(requester);
                dbManager.saveBackup();

                // Notify requester
                sessionManager.pushNotification(requester, "درخواست عضویت شما در باشگاه '" + club.name + "' رد شد.");
            }
            return makeSuccessResponse("درخواست عضویت کاربر رد شد.", null);
        }

        private void updateActiveFundraisersTarget(Model.BookClub club, String newMember) {
            // If there's an active fundraiser in this club, the target must increase because a new member without the book joined
            for (Model.Book book : dbManager.getBooksList()) {
                Model.Fundraiser fr = dbManager.getFundraiser(club.id, book.id);
                if (fr != null && !fr.completed) {
                    Model.User user = dbManager.getUser(newMember);
                    if (user != null && !user.library.containsKey(fr.bookId)) {
                        fr.targetAmount += book.price;
                        sessionManager.broadcastToUsers(club.members, 
                            "عضو جدید '" + newMember + "' به باشگاه اضافه شد. مبلغ هدف کمپین کتاب '" + book.title + "' به " + fr.targetAmount + " ریال افزایش یافت.");
                    }
                }
            }
        }

        private String handleCharge(String username, Map<String, Object> data) throws Exception {
            if (data == null) throw new Exception("مبلغ شارژ الزامی است.");
            long amount = ((Number) data.get("amount")).longValue();
            if (amount <= 0) {
                throw new Exception("مبلغ شارژ باید بیشتر از صفر باشد.");
            }

            Object lock = dbManager.getStateLock();
            synchronized (lock) {
                Model.User user = dbManager.getUser(username);
                user.balance += amount;
                dbManager.saveBackup();

                Map<String, Object> respData = new LinkedHashMap<>();
                respData.put("balance", user.balance);
                return makeSuccessResponse("حساب شما با موفقیت شارژ شد.", respData);
            }
        }

        private String handleBuyBook(String username, Map<String, Object> data) throws Exception {
            if (data == null) throw new Exception("شناسه کتاب الزامی است.");
            String bookId = (String) data.get("bookId");

            Object lock = dbManager.getStateLock();
            synchronized (lock) {
                Model.Book book = dbManager.getBook(bookId);
                if (book == null) throw new Exception("کتابی با این شناسه یافت نشد.");

                Model.User user = dbManager.getUser(username);
                if (user.library.containsKey(bookId)) {
                    throw new Exception("شما قبلاً این کتاب را خریداری کرده‌اید.");
                }

                if (user.balance < book.price) {
                    throw new Exception("موجودی حساب کافی نیست. قیمت کتاب: " + book.price + "، موجودی شما: " + user.balance);
                }

                // Deduct balance and add book
                user.balance -= book.price;
                Model.LibraryBookState state = new Model.LibraryBookState(bookId);
                user.library.put(bookId, state);

                dbManager.saveBackup();

                // Trigger fundraiser reduction logic
                fundraiserService.handleIndependentBookPurchase(username, bookId);

                Map<String, Object> respData = new LinkedHashMap<>();
                respData.put("balance", user.balance);
                return makeSuccessResponse("خرید کتاب '" + book.title + "' با موفقیت انجام شد و به کتابخانه کتاب‌های مطالعه‌نشدهٔ شما اضافه گردید.", respData);
            }
        }

        private String handleSubmitProgress(String username, Map<String, Object> data) throws Exception {
            if (data == null) throw new Exception("اطلاعات پیشرفت ناقص است.");
            String bookId = (String) data.get("bookId");
            int page = ((Number) data.get("page")).intValue();

            Object lock = dbManager.getStateLock();
            synchronized (lock) {
                Model.User user = dbManager.getUser(username);
                Model.LibraryBookState state = user.library.get(bookId);
                if (state == null || state.borrowedFrom != null) {
                    throw new Exception("این کتاب در مجموعه شما نیست.");
                }
                if (state.locked) {
                    throw new Exception("این کتاب در حال حاضر به امانت داده شده و قفل است.");
                }

                Model.Book book = dbManager.getBook(bookId);
                if (book == null) throw new Exception("کتاب یافت نشد.");

                if (page < 0 || page > book.totalPages) {
                    throw new Exception("شماره صفحه معتبر نیست. باید بین ۰ و " + book.totalPages + " باشد.");
                }

                // Special rule: Faust (b101) cannot be read (completed)
                if (bookId.equals("b101") && page == book.totalPages) {
                    throw new Exception("کتاب فاوست از گوته هیچ‌وقت نمی‌تواند کاملاً خوانده شود!");
                }

                // Update progress
                state.currentPage = page;
                if (page == 0) {
                    state.status = "NOT_READ";
                } else if (page == book.totalPages) {
                    state.status = "READ";
                } else {
                    state.status = "READING";
                }

                dbManager.saveBackup();

                Map<String, Object> respData = new LinkedHashMap<>();
                respData.put("status", state.status);
                respData.put("currentPage", state.currentPage);
                return makeSuccessResponse("پیشرفت مطالعه با موفقیت ثبت شد.", respData);
            }
        }

        private String handleViewClub(String username, Map<String, Object> data) throws Exception {
            if (data == null) throw new Exception("شناسه باشگاه الزامی است.");
            String clubId = (String) data.get("clubId");

            Object lock = dbManager.getStateLock();
            synchronized (lock) {
                Model.BookClub club = dbManager.getClub(clubId);
                if (club == null) throw new Exception("باشگاه یافت نشد.");
                if (!club.members.contains(username)) {
                    throw new Exception("شما عضو این باشگاه نیستید.");
                }

                return makeSuccessResponse("جزئیات باشگاه:", club.toMap());
            }
        }

        private String handleClubMembers(String username, Map<String, Object> data) throws Exception {
            if (data == null) throw new Exception("شناسه باشگاه الزامی است.");
            String clubId = (String) data.get("clubId");

            Object lock = dbManager.getStateLock();
            synchronized (lock) {
                Model.BookClub club = dbManager.getClub(clubId);
                if (club == null) throw new Exception("باشگاه یافت نشد.");
                if (!club.members.contains(username)) {
                    throw new Exception("شما عضو این باشگاه نیستید.");
                }

                Map<String, Object> respData = new LinkedHashMap<>();
                respData.put("members", new ArrayList<>(club.members));
                respData.put("ownerUsername", club.ownerUsername);
                respData.put("pendingRequests", new ArrayList<>(club.pendingRequests));

                return makeSuccessResponse("لیست اعضای باشگاه:", respData);
            }
        }

        private String handleRemoveMember(String owner, Map<String, Object> data) throws Exception {
            if (data == null) throw new Exception("اطلاعات ناقص است.");
            String clubId = (String) data.get("clubId");
            String target = (String) data.get("userId");

            Object lock = dbManager.getStateLock();
            synchronized (lock) {
                Model.BookClub club = dbManager.getClub(clubId);
                if (club == null) throw new Exception("باشگاه یافت نشد.");
                if (!club.ownerUsername.equals(owner)) {
                    throw new Exception("فقط مالک باشگاه می‌تواند اعضا را اخراج کند.");
                }
                if (target.equals(owner)) {
                    throw new Exception("نمی‌توانید خودتان را از باشگاه اخراج کنید.");
                }
                if (!club.members.contains(target)) {
                    throw new Exception("کاربر مورد نظر عضو این باشگاه نیست.");
                }

                club.members.remove(target);
                dbManager.saveBackup();

                // Notify target in real-time
                sessionManager.pushNotification(target, "شما از باشگاه '" + club.name + "' اخراج شدید.");
                
                // Recalculate target for active fundraisers (they might reduce because a member left)
                recalculateFundraisersOnMemberLeave(club, target);
            }
            return makeSuccessResponse("کاربر با موفقیت از باشگاه حذف شد.", null);
        }

        private void recalculateFundraisersOnMemberLeave(Model.BookClub club, String leftMember) {
            for (Model.Book book : dbManager.getBooksList()) {
                Model.Fundraiser fr = dbManager.getFundraiser(club.id, book.id);
                if (fr != null && !fr.completed) {
                    Model.User user = dbManager.getUser(leftMember);
                    if (user != null && !user.library.containsKey(fr.bookId)) {
                        fr.targetAmount -= book.price;
                        if (fr.targetAmount < 0) fr.targetAmount = 0;

                        sessionManager.broadcastToUsers(club.members, 
                            "کاربر '" + leftMember + "' باشگاه را ترک کرد. مبلغ هدف کمپین کتاب '" + book.title + "' به " + fr.targetAmount + " ریال کاهش یافت.");

                        if (fr.currentAmount >= fr.targetAmount) {
                            long excess = fr.currentAmount - fr.targetAmount;
                            if (excess > 0 && !fr.donations.isEmpty()) {
                                refundExcessOnLeave(fr, excess, club);
                            }
                            completeFundraiserOnLeave(fr, club, book.title);
                        }
                    }
                }
            }
        }

        private void refundExcessOnLeave(Model.Fundraiser fr, long excess, Model.BookClub club) {
            long remainingRefund = excess;
            for (int i = fr.donations.size() - 1; i >= 0 && remainingRefund > 0; i--) {
                Model.Donation don = fr.donations.get(i);
                Model.User donor = dbManager.getUser(don.username);
                if (donor != null) {
                    long refundAmount = Math.min(don.amount, remainingRefund);
                    donor.balance += refundAmount;
                    don.amount -= refundAmount;
                    fr.currentAmount -= refundAmount;
                    remainingRefund -= refundAmount;

                    String refundMsg = "مبلغ مازاد " + refundAmount + " ریال به حساب '" + don.username + "' برگشت داده شد.";
                    sessionManager.broadcastToUsers(club.members, refundMsg);

                    if (don.amount == 0) {
                        fr.donations.remove(i);
                    }
                }
            }
        }

        private void completeFundraiserOnLeave(Model.Fundraiser fr, Model.BookClub club, String bookTitle) {
            fr.completed = true;
            List<String> recipients = new ArrayList<>();
            for (String member : club.members) {
                Model.User mUser = dbManager.getUser(member);
                if (mUser != null) {
                    if (!mUser.library.containsKey(fr.bookId)) {
                        Model.LibraryBookState state = new Model.LibraryBookState(fr.bookId);
                        mUser.library.put(fr.bookId, state);
                        recipients.add(member);
                    }
                }
            }
            String compMsg = "کمپین کتاب '" + bookTitle + "' به دلیل کاهش مبلغ هدف تکمیل شد.";
            sessionManager.broadcastToUsers(club.members, compMsg);
            for (String recipient : recipients) {
                sessionManager.pushNotification(recipient, "کتاب '" + bookTitle + "' به کتابخانه شما (مطالعه‌نشده) اضافه شد.");
            }
        }

        private String handleCreateFundraiser(String username, Map<String, Object> data) throws Exception {
            if (data == null) throw new Exception("اطلاعات ناقص است.");
            String clubId = (String) data.get("clubId");
            String bookId = (String) data.get("bookId");
            fundraiserService.createFundraiser(clubId, bookId, username);
            return makeSuccessResponse("کمپین جمع‌آوری مالی با موفقیت ایجاد شد.", null);
        }

        private String handleDonate(String username, Map<String, Object> data) throws Exception {
            if (data == null) throw new Exception("اطلاعات ناقص است.");
            String clubId = (String) data.get("clubId");
            String bookId = (String) data.get("bookId");
            long amount = ((Number) data.get("amount")).longValue();
            fundraiserService.donate(clubId, bookId, username, amount);
            return makeSuccessResponse("پرداخت دونیت با موفقیت ثبت شد.", null);
        }

        private String handleAddComment(String username, Map<String, Object> data) throws Exception {
            if (data == null) throw new Exception("اطلاعات ناقص است.");
            String clubId = (String) data.get("clubId");
            String text = (String) data.get("text");

            if (text == null || text.trim().isEmpty()) {
                throw new Exception("متن نظر نمی‌تواند خالی باشد.");
            }

            Object lock = dbManager.getStateLock();
            synchronized (lock) {
                Model.BookClub club = dbManager.getClub(clubId);
                if (club == null) throw new Exception("باشگاه یافت نشد.");
                if (!club.members.contains(username)) {
                    throw new Exception("شما عضو این باشگاه نیستید.");
                }

                dbManager.addComment(clubId, username, text.trim());

                // Broadcast comment notification to other members
                String msg = "کاربر '" + username + "' نظر جدیدی در باشگاه '" + club.name + "' ثبت کرد.";
                sessionManager.broadcastToUsers(club.members, msg);
            }
            return makeSuccessResponse("نظر شما با موفقیت ثبت شد.", null);
        }

        private String handleLendBook(String username, Map<String, Object> data) throws Exception {
            if (data == null) throw new Exception("اطلاعات امانت ناقص است.");
            String borrower = (String) data.get("borrower");
            String bookId = (String) data.get("bookId");
            lendService.lendBook(username, borrower, bookId);
            return makeSuccessResponse("درخواست امانت با موفقیت ثبت و اجرا شد.", null);
        }

        // Helpers for standard response JSONs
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
}
