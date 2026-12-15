package server;

import shared.Model;
import java.util.*;

public class FundraiserService {
    private final DatabaseManager dbManager;
    private final SessionManager sessionManager;

    public FundraiserService(DatabaseManager dbManager, SessionManager sessionManager) {
        this.dbManager = dbManager;
        this.sessionManager = sessionManager;
    }

    // Create Fundraiser
    public void createFundraiser(String clubId, String bookId, String creatorUsername) throws Exception {
        Object lock = dbManager.getStateLock();
        synchronized (lock) {
            Model.BookClub club = dbManager.getClub(clubId);
            if (club == null) {
                throw new Exception("باشگاه یافت نشد.");
            }
            if (!club.members.contains(creatorUsername)) {
                throw new Exception("شما عضو این باشگاه نیستید.");
            }

            Model.Book book = dbManager.getBook(bookId);
            if (book == null) {
                throw new Exception("کتاب یافت نشد.");
            }

            Model.Fundraiser existing = dbManager.getFundraiser(clubId, bookId);
            if (existing != null && !existing.completed) {
                throw new Exception("یک کمپین فعال برای این کتاب در این باشگاه وجود دارد.");
            }

            // Calculate Target Amount
            // How many members DO NOT have this book in any of their libraries
            int membersWithoutBook = 0;
            for (String member : club.members) {
                Model.User mUser = dbManager.getUser(member);
                if (mUser != null) {
                    if (!mUser.library.containsKey(bookId)) {
                        membersWithoutBook++;
                    }
                }
            }

            if (membersWithoutBook == 0) {
                throw new Exception("تمام اعضای باشگاه این کتاب را دارند.");
            }

            long targetAmount = membersWithoutBook * book.price;
            Model.Fundraiser fundraiser = new Model.Fundraiser(bookId, clubId, targetAmount);
            dbManager.putFundraiser(fundraiser);

            // Notify all club members
            String msg = "کمپین جدیدی برای کتاب '" + book.title + "' توسط '" + creatorUsername + "' در باشگاه ایجاد شد. مبلغ هدف: " + targetAmount + " ریال";
            sessionManager.broadcastToUsers(club.members, msg);
        }
    }

    // Donate
    public void donate(String clubId, String bookId, String donorUsername, long amount) throws Exception {
        if (amount <= 0) {
            throw new Exception("مبلغ دونیت باید مثبت باشد.");
        }

        Object lock = dbManager.getStateLock();
        synchronized (lock) {
            Model.BookClub club = dbManager.getClub(clubId);
            if (club == null) {
                throw new Exception("باشگاه یافت نشد.");
            }
            if (!club.members.contains(donorUsername)) {
                throw new Exception("شما عضو این باشگاه نیستید.");
            }

            Model.Fundraiser fr = dbManager.getFundraiser(clubId, bookId);
            if (fr == null || fr.completed) {
                throw new Exception("کمپین فعالی برای این کتاب وجود ندارد.");
            }

            Model.User user = dbManager.getUser(donorUsername);
            if (user == null) {
                throw new Exception("کاربر یافت نشد.");
            }

            long needed = fr.targetAmount - fr.currentAmount;
            if (needed <= 0) {
                throw new Exception("کمپین قبلاً تکمیل شده است.");
            }

            long actualDonate = amount;
            if (actualDonate > needed) {
                actualDonate = needed; // Over-donation protection
            }

            if (user.balance < actualDonate) {
                throw new Exception("موجودی حساب کافی نیست. موجودی فعلی: " + user.balance + " ریال");
            }

            // Deduct and Add
            user.balance -= actualDonate;
            fr.currentAmount += actualDonate;
            fr.donations.add(new Model.Donation(donorUsername, actualDonate, System.currentTimeMillis()));

            Model.Book book = dbManager.getBook(bookId);
            String bookTitle = book != null ? book.title : bookId;

            // Notify donation
            String donMsg = "کاربر '" + donorUsername + "' مبلغ " + actualDonate + " ریال به کمپین کتاب '" + bookTitle + "' اهدا کرد.";
            sessionManager.broadcastToUsers(club.members, donMsg);

            // Check completion
            if (fr.currentAmount >= fr.targetAmount) {
                completeFundraiser(fr, club, bookTitle);
            }
            dbManager.saveBackup();
        }
    }

    // Handled when a member buys a book independently
    public void handleIndependentBookPurchase(String username, String bookId) {
        Object lock = dbManager.getStateLock();
        synchronized (lock) {
            Model.Book book = dbManager.getBook(bookId);
            if (book == null) return;

            // Find all active fundraisers for this book in clubs where this user is a member
            for (Model.BookClub club : dbManager.getClubsList()) {
                if (club.members.contains(username)) {
                    Model.Fundraiser fr = dbManager.getFundraiser(club.id, bookId);
                    if (fr != null && !fr.completed) {
                        // This user was counted in the fundraiser, but now they bought it independently.
                        // Reduce the target amount by the price of 1 book.
                        fr.targetAmount -= book.price;
                        if (fr.targetAmount < 0) fr.targetAmount = 0;

                        String alertMsg = "کاربر '" + username + "' کتاب '" + book.title + "' را مستقلاً خرید. مبلغ هدف کمپین به " + fr.targetAmount + " ریال کاهش یافت.";
                        sessionManager.broadcastToUsers(club.members, alertMsg);

                        // Check if current amount exceeds the new target
                        if (fr.currentAmount >= fr.targetAmount) {
                            long excess = fr.currentAmount - fr.targetAmount;
                            if (excess > 0 && !fr.donations.isEmpty()) {
                                // Refund the excess to the last donor(s)
                                refundExcess(fr, excess, club);
                            }
                            completeFundraiser(fr, club, book.title);
                        }
                        dbManager.saveBackup();
                    }
                }
            }
        }
    }

    private void refundExcess(Model.Fundraiser fr, long excess, Model.BookClub club) {
        long remainingRefund = excess;
        // Work backwards from last donation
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

    private void completeFundraiser(Model.Fundraiser fr, Model.BookClub club, String bookTitle) {
        fr.completed = true;

        // Add the book to the "Want to Read" library of all members who do not have it
        List<String> recipients = new ArrayList<>();
        for (String member : club.members) {
            Model.User mUser = dbManager.getUser(member);
            if (mUser != null) {
                if (!mUser.library.containsKey(fr.bookId)) {
                    Model.LibraryBookState newState = new Model.LibraryBookState(fr.bookId);
                    mUser.library.put(fr.bookId, newState);
                    recipients.add(member);
                }
            }
        }
        dbManager.saveBackup();

        // Notify fundraiser completion
        String compMsg = "کمپین کتاب '" + bookTitle + "' با موفقیت به پایان رسید و کتاب به کتابخانه افراد نیازمند اضافه شد.";
        sessionManager.broadcastToUsers(club.members, compMsg);

        // Individual notifications to the recipients
        for (String recipient : recipients) {
            sessionManager.pushNotification(recipient, "کتاب '" + bookTitle + "' از طریق کمپین به کتابخانه شما (مطالعه‌نشده) اضافه شد.");
        }
    }
}
