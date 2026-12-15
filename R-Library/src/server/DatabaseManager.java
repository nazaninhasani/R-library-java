package server;

import shared.Model;
import shared.JSON;
import java.io.*;
import java.sql.*;
import java.util.*;

public class DatabaseManager {
    private static final String BACKUP_FILE = "backup.ser";
    private static final String DB_URL = "jdbc:sqlite:database.db";

    // Core In-Memory State
    private Map<String, Model.User> users = new HashMap<>();
    private Map<String, Model.Book> books = new LinkedHashMap<>();
    private Map<String, Model.BookClub> clubs = new HashMap<>();
    private Map<String, Model.Fundraiser> fundraisers = new HashMap<>(); // key: clubId + "_" + bookId
    private List<Model.LendRecord> lendingRecords = new ArrayList<>();

    private final Object stateLock = new Object();

    public DatabaseManager() {
        initCommentsDatabase();
        loadBooks();
        loadStateFromBackup();
    }

    // Initialize comments table in SQLite
    private void initCommentsDatabase() {
        try {
            Class.forName("org.sqlite.JDBC");
            try (Connection conn = DriverManager.getConnection(DB_URL);
                 Statement stmt = conn.createStatement()) {
                String sql = "CREATE TABLE IF NOT EXISTS comments (" +
                             "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                             "club_id TEXT NOT NULL," +
                             "username TEXT NOT NULL," +
                             "comment_text TEXT NOT NULL," +
                             "created_at INTEGER NOT NULL" +
                             ");";
                stmt.execute(sql);
            }
        } catch (Exception e) {
            System.err.println("Error initializing SQLite database: " + e.getMessage());
            e.printStackTrace();
        }
    }

    // Load Books from books.json
    private void loadBooks() {
        File jsonFile = new File("books.json");
        if (!jsonFile.exists()) {
            System.err.println("books.json not found in working directory!");
            return;
        }

        try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(jsonFile), "UTF-8"))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line);
            }
            Object parsed = JSON.parse(sb.toString());
            if (parsed instanceof List) {
                List<?> list = (List<?>) parsed;
                for (Object item : list) {
                    if (item instanceof Map) {
                        @SuppressWarnings("unchecked")
                        Model.Book book = Model.Book.fromMap((Map<String, Object>) item);
                        books.put(book.id, book);
                    }
                }
                System.out.println("Loaded " + books.size() + " books from books.json successfully.");
            }
        } catch (Exception e) {
            System.err.println("Error parsing books.json: " + e.getMessage());
            e.printStackTrace();
        }
    }

    // Deserialize State from backup.ser
    @SuppressWarnings("unchecked")
    private void loadStateFromBackup() {
        File file = new File(BACKUP_FILE);
        if (!file.exists()) {
            System.out.println("No backup file found. Starting with clean state.");
            return;
        }
        synchronized (stateLock) {
            try (ObjectInputStream ois = new ObjectInputStream(new FileInputStream(file))) {
                users = (Map<String, Model.User>) ois.readObject();
                clubs = (Map<String, Model.BookClub>) ois.readObject();
                fundraisers = (Map<String, Model.Fundraiser>) ois.readObject();
                lendingRecords = (List<Model.LendRecord>) ois.readObject();
                System.out.println("Successfully restored system state from " + BACKUP_FILE);
            } catch (Exception e) {
                System.err.println("Failed to restore state from backup: " + e.getMessage());
                System.out.println("Starting with clean state.");
            }
        }
    }

    // Atomic Serialized Backup Write
    public void saveBackup() {
        synchronized (stateLock) {
            File tempFile = new File(BACKUP_FILE + ".tmp");
            File mainFile = new File(BACKUP_FILE);

            try (ObjectOutputStream oos = new ObjectOutputStream(new FileOutputStream(tempFile))) {
                oos.writeObject(users);
                oos.writeObject(clubs);
                oos.writeObject(fundraisers);
                oos.writeObject(lendingRecords);
                oos.flush();
            } catch (IOException e) {
                System.err.println("Failed to write temporary backup file: " + e.getMessage());
                return;
            }

            // Rename temp to main file atomically
            if (mainFile.exists() && !mainFile.delete()) {
                System.err.println("Could not delete old backup file to replace it.");
            }
            if (tempFile.renameTo(mainFile)) {
                System.out.println("System state backup saved successfully.");
            } else {
                System.err.println("Failed to rename temporary backup to " + BACKUP_FILE);
            }
        }
    }

    // Comments Section (SQLite via JDBC)
    public void addComment(String clubId, String username, String text) {
        try (Connection conn = DriverManager.getConnection(DB_URL);
             PreparedStatement ps = conn.prepareStatement(
                     "INSERT INTO comments (club_id, username, comment_text, created_at) VALUES (?, ?, ?, ?)")) {
            ps.setString(1, clubId);
            ps.setString(2, username);
            ps.setString(3, text);
            ps.setLong(4, System.currentTimeMillis());
            ps.executeUpdate();
        } catch (SQLException e) {
            System.err.println("Database error adding comment: " + e.getMessage());
        }
    }

    public List<Map<String, Object>> getComments(String clubId) {
        List<Map<String, Object>> comments = new ArrayList<>();
        try (Connection conn = DriverManager.getConnection(DB_URL);
             PreparedStatement ps = conn.prepareStatement(
                     "SELECT username, comment_text, created_at FROM comments WHERE club_id = ? ORDER BY created_at ASC")) {
            ps.setString(1, clubId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Map<String, Object> c = new LinkedHashMap<>();
                    c.put("username", rs.getString("username"));
                    c.put("text", rs.getString("comment_text"));
                    c.put("timestamp", rs.getLong("created_at"));
                    comments.add(c);
                }
            }
        } catch (SQLException e) {
            System.err.println("Database error loading comments: " + e.getMessage());
        }
        return comments;
    }

    // --- State Operations (Thread Safe) ---

    public Object getStateLock() {
        return stateLock;
    }

    public Model.User getUser(String username) {
        synchronized (stateLock) {
            return users.get(username);
        }
    }

    public void registerUser(String username, String passwordHash, String salt) {
        synchronized (stateLock) {
            users.put(username, new Model.User(username, passwordHash, salt));
        }
    }

    public Model.Book getBook(String bookId) {
        return books.get(bookId); // Read-only after loading
    }

    public List<Model.Book> getBooksList() {
        return new ArrayList<>(books.values());
    }

    public Model.BookClub getClub(String clubId) {
        synchronized (stateLock) {
            return clubs.get(clubId);
        }
    }

    public List<Model.BookClub> getClubsList() {
        synchronized (stateLock) {
            return new ArrayList<>(clubs.values());
        }
    }

    public void addClub(Model.BookClub club) {
        synchronized (stateLock) {
            clubs.put(club.id, club);
        }
    }

    public Model.Fundraiser getFundraiser(String clubId, String bookId) {
        synchronized (stateLock) {
            return fundraisers.get(clubId + "_" + bookId);
        }
    }

    public void putFundraiser(Model.Fundraiser fundraiser) {
        synchronized (stateLock) {
            fundraisers.put(fundraiser.clubId + "_" + fundraiser.bookId, fundraiser);
        }
    }

    public List<Model.LendRecord> getLendingRecords() {
        synchronized (stateLock) {
            return lendingRecords;
        }
    }

    public void addLendRecord(Model.LendRecord record) {
        synchronized (stateLock) {
            lendingRecords.add(record);
        }
    }
}
