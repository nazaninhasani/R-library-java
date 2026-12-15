package server;

import shared.Model;
import java.util.*;
import java.util.concurrent.*;

public class LendService {
    private final DatabaseManager dbManager;
    private final SessionManager sessionManager;
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
    private final Map<String, ScheduledFuture<?>> activeTimers = new ConcurrentHashMap<>();

    public LendService(DatabaseManager dbManager, SessionManager sessionManager) {
        this.dbManager = dbManager;
        this.sessionManager = sessionManager;
    }

    // Recover pending lend timers at startup
    public void recoverLendTimers() {
        Object lock = dbManager.getStateLock();
        synchronized (lock) {
            long now = System.currentTimeMillis();
            for (Model.LendRecord record : dbManager.getLendingRecords()) {
                if (record.active) {
                    if (record.endTime <= now) {
                        System.out.println("Lend record for book " + record.bookId + " from " + record.owner + " to " + record.borrower + " expired during offline time. Returning now.");
                        returnBook(record);
                    } else {
                        long delay = record.endTime - now;
                        scheduleReturn(record, delay);
                        System.out.println("Rescheduled return timer for book " + record.bookId + " from " + record.owner + " to " + record.borrower + " in " + (delay / 1000) + " seconds.");
                    }
                }
            }
        }
    }

    // Lend Book
    public void lendBook(String ownerUsername, String borrowerUsername, String bookId) throws Exception {
        if (ownerUsername.equals(borrowerUsername)) {
            throw new Exception("نمی‌توانید به خودتان کتاب امانت دهید.");
        }

        Object lock = dbManager.getStateLock();
        synchronized (lock) {
            Model.User owner = dbManager.getUser(ownerUsername);
            Model.User borrower = dbManager.getUser(borrowerUsername);
            if (owner == null) throw new Exception("کاربر مالک یافت نشد.");
            if (borrower == null) throw new Exception("کاربر گیرنده یافت نشد.");

            Model.Book book = dbManager.getBook(bookId);
            if (book == null) throw new Exception("کتاب یافت نشد.");

            Model.LibraryBookState ownerState = owner.library.get(bookId);
            if (ownerState == null) {
                throw new Exception("شما این کتاب را خریداری نکرده‌اید.");
            }
            if (ownerState.locked) {
                throw new Exception("این کتاب در حال حاضر قفل یا امانت داده شده است.");
            }
            if (ownerState.borrowedFrom != null) {
                throw new Exception("این کتاب امانتی است و نمی‌توانید آن را دوباره امانت دهید.");
            }

            // Check if borrower already owns the book in any form
            Model.LibraryBookState borrowerState = borrower.library.get(bookId);
            if (borrowerState != null) {
                throw new Exception("کاربر هدف در حال حاضر این کتاب را در کتابخانه خود دارد.");
            }

            // Lock book in owner's account
            ownerState.locked = true;
            ownerState.lentTo = borrowerUsername;

            // Add book to borrower's account
            Model.LibraryBookState newBorrowerState = new Model.LibraryBookState(bookId);
            newBorrowerState.currentPage = 0;
            newBorrowerState.status = "READING"; // Set status to Currently Reading
            newBorrowerState.borrowedFrom = ownerUsername;
            borrower.library.put(bookId, newBorrowerState);

            // Record lend record
            long durationMs = 3 * 60 * 1000; // 3 minutes
            long endTime = System.currentTimeMillis() + durationMs;
            Model.LendRecord record = new Model.LendRecord(ownerUsername, borrowerUsername, bookId, endTime);
            dbManager.addLendRecord(record);

            // Schedule auto return
            scheduleReturn(record, durationMs);

            // Push notifications
            String msg = "کتاب '" + book.title + "' از طرف '" + ownerUsername + "' به مدت ۳ دقیقه به '" + borrowerUsername + "' امانت داده شد.";
            sessionManager.pushNotification(ownerUsername, msg);
            sessionManager.pushNotification(borrowerUsername, msg);
        }
    }

    private void scheduleReturn(Model.LendRecord record, long delayMs) {
        String key = record.owner + "_" + record.borrower + "_" + record.bookId;
        ScheduledFuture<?> future = scheduler.schedule(() -> {
            Object lock = dbManager.getStateLock();
            synchronized (lock) {
                returnBook(record);
                activeTimers.remove(key);
            }
        }, delayMs, TimeUnit.MILLISECONDS);
        activeTimers.put(key, future);
    }

    // Return book process (Thread Safe)
    private void returnBook(Model.LendRecord record) {
        Object lock = dbManager.getStateLock();
        synchronized (lock) {
            record.active = false;

            Model.User owner = dbManager.getUser(record.owner);
            Model.User borrower = dbManager.getUser(record.borrower);
            Model.Book book = dbManager.getBook(record.bookId);
            String bookTitle = book != null ? book.title : record.bookId;

            if (owner != null) {
                Model.LibraryBookState ownerState = owner.library.get(record.bookId);
                if (ownerState != null) {
                    ownerState.locked = false;
                    ownerState.lentTo = null;
                }
            }

            if (borrower != null) {
                Model.LibraryBookState borrowerState = borrower.library.get(record.bookId);
                // Remove only if it was indeed borrowed from this owner
                if (borrowerState != null && record.owner.equals(borrowerState.borrowedFrom)) {
                    borrower.library.remove(record.bookId);
                }
            }

            // Save state immediately
            dbManager.saveBackup();

            // Push notifications
            String msg = "مدت زمان امانت کتاب '" + bookTitle + "' به پایان رسید و کتاب به کتابخانه '" + record.owner + "' بازگردانده شد.";
            sessionManager.pushNotification(record.owner, msg);
            sessionManager.pushNotification(record.borrower, msg);
        }
    }

    public void shutdown() {
        scheduler.shutdown();
    }
}
