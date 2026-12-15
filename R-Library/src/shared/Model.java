package shared;

import java.io.Serializable;
import java.util.*;

public class Model {

    public static class Book implements Serializable {
        private static final long serialVersionUID = 1L;
        public String id;
        public String title;
        public String author;
        public long price;
        public int totalPages;
        public String genre;
        public int publishYear;

        public Book() {}

        public Book(String id, String title, String author, long price, int totalPages, String genre, int publishYear) {
            this.id = id;
            this.title = title;
            this.author = author;
            this.price = price;
            this.totalPages = totalPages;
            this.genre = genre;
            this.publishYear = publishYear;
        }

        public Map<String, Object> toMap() {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("id", id);
            map.put("title", title);
            map.put("author", author);
            map.put("price", price);
            map.put("totalPages", totalPages);
            map.put("genre", genre);
            map.put("publishYear", publishYear);
            return map;
        }

        public static Book fromMap(Map<String, Object> map) {
            Book b = new Book();
            b.id = (String) map.get("id");
            b.title = (String) map.get("title");
            b.author = (String) map.get("author");
            b.price = ((Number) map.get("price")).longValue();
            b.totalPages = ((Number) map.get("totalPages")).intValue();
            b.genre = (String) map.get("genre");
            b.publishYear = ((Number) map.get("publishYear")).intValue();
            return b;
        }
    }

    public static class LibraryBookState implements Serializable {
        private static final long serialVersionUID = 1L;
        public String bookId;
        public int currentPage;
        public String status; // "NOT_READ", "READING", "READ"
        public boolean locked; // locked if lent to someone
        public String lentTo;
        public String borrowedFrom;

        public LibraryBookState() {}

        public LibraryBookState(String bookId) {
            this.bookId = bookId;
            this.currentPage = 0;
            this.status = "NOT_READ";
            this.locked = false;
            this.lentTo = null;
            this.borrowedFrom = null;
        }

        public Map<String, Object> toMap() {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("bookId", bookId);
            map.put("currentPage", currentPage);
            map.put("status", status);
            map.put("locked", locked);
            map.put("lentTo", lentTo);
            map.put("borrowedFrom", borrowedFrom);
            return map;
        }
    }

    public static class User implements Serializable {
        private static final long serialVersionUID = 1L;
        public String username;
        public String passwordHash;
        public String salt;
        public long balance;
        // bookId -> LibraryBookState
        public Map<String, LibraryBookState> library = new LinkedHashMap<>();

        public User() {}

        public User(String username, String passwordHash, String salt) {
            this.username = username;
            this.passwordHash = passwordHash;
            this.salt = salt;
            this.balance = 0;
        }

        public Map<String, Object> toMap() {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("username", username);
            map.put("balance", balance);
            List<Map<String, Object>> libList = new ArrayList<>();
            for (LibraryBookState state : library.values()) {
                libList.add(state.toMap());
            }
            map.put("library", libList);
            return map;
        }
    }

    public static class BookClub implements Serializable {
        private static final long serialVersionUID = 1L;
        public String id;
        public String name;
        public String ownerUsername;
        public Set<String> members = new LinkedHashSet<>();
        public Set<String> pendingRequests = new LinkedHashSet<>();

        public BookClub() {}

        public BookClub(String id, String name, String ownerUsername) {
            this.id = id;
            this.name = name;
            this.ownerUsername = ownerUsername;
            this.members.add(ownerUsername); // Owner is member
        }

        public Map<String, Object> toMap() {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("id", id);
            map.put("name", name);
            map.put("ownerUsername", ownerUsername);
            map.put("members", new ArrayList<>(members));
            map.put("pendingRequests", new ArrayList<>(pendingRequests));
            return map;
        }
    }

    public static class Donation implements Serializable {
        private static final long serialVersionUID = 1L;
        public String username;
        public long amount;
        public long timestamp;

        public Donation() {}

        public Donation(String username, long amount, long timestamp) {
            this.username = username;
            this.amount = amount;
            this.timestamp = timestamp;
        }

        public Map<String, Object> toMap() {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("username", username);
            map.put("amount", amount);
            map.put("timestamp", timestamp);
            return map;
        }
    }

    public static class Fundraiser implements Serializable {
        private static final long serialVersionUID = 1L;
        public String bookId;
        public String clubId;
        public long targetAmount;
        public long currentAmount;
        public List<Donation> donations = new ArrayList<>();
        public boolean completed;

        public Fundraiser() {}

        public Fundraiser(String bookId, String clubId, long targetAmount) {
            this.bookId = bookId;
            this.clubId = clubId;
            this.targetAmount = targetAmount;
            this.currentAmount = 0;
            this.completed = false;
        }

        public Map<String, Object> toMap() {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("bookId", bookId);
            map.put("clubId", clubId);
            map.put("targetAmount", targetAmount);
            map.put("currentAmount", currentAmount);
            List<Map<String, Object>> donList = new ArrayList<>();
            for (Donation don : donations) {
                donList.add(don.toMap());
            }
            map.put("donations", donList);
            map.put("completed", completed);
            return map;
        }
    }

    public static class LendRecord implements Serializable {
        private static final long serialVersionUID = 1L;
        public String owner;
        public String borrower;
        public String bookId;
        public long endTime; // epoch ms
        public boolean active;

        public LendRecord() {}

        public LendRecord(String owner, String borrower, String bookId, long endTime) {
            this.owner = owner;
            this.borrower = borrower;
            this.bookId = bookId;
            this.endTime = endTime;
            this.active = true;
        }
    }
}
