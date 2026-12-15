package shared;

public class Protocol {
    public static final int TCP_PORT = 18080;
    public static final int UDP_PORT = 18081;

    // JSON Keys
    public static final String KEY_COMMAND = "command";
    public static final String KEY_TOKEN = "token";
    public static final String KEY_DATA = "data";
    public static final String KEY_PAYLOAD = "payload";
    public static final String KEY_STATUS = "status";
    public static final String KEY_MESSAGE = "message";

    // Status Values
    public static final String STATUS_SUCCESS = "success";
    public static final String STATUS_ERROR = "error";
    public static final String STATUS_UNAUTHORIZED = "unauthorized";

    // Commands List
    public static final String CMD_REGISTER = "register";
    public static final String CMD_LOGIN = "login";
    public static final String CMD_LOGOUT = "logout";
    public static final String CMD_CREATE_CLUB = "create_club";
    public static final String CMD_LIST_CLUBS = "list_clubs";
    public static final String CMD_TOTAL_LIST_CLUBS = "total_list_clubs";
    public static final String CMD_JOIN = "join";
    public static final String CMD_ACCEPT_JOIN = "accept_join_request";
    public static final String CMD_DENY_JOIN = "deny_join_request";
    public static final String CMD_CHARGE = "charge_account";
    public static final String CMD_SHOW_BALANCE = "show_balance";
    public static final String CMD_MARKET_BOOKS = "list_market_books";
    public static final String CMD_BUY_BOOK = "buy_book";
    public static final String CMD_SUBMIT_PROGRESS = "submit_progress";
    public static final String CMD_LIST_NOT_READ = "list_not_read_library";
    public static final String CMD_LIST_READING = "list_reading_library";
    public static final String CMD_LIST_READ = "list_read_library";
    public static final String CMD_VIEW_CLUB = "view_club";

    // Club Mode Commands
    public static final String CMD_CLUB_MEMBERS = "list_club_members";
    public static final String CMD_REMOVE_MEMBER = "remove_member";
    public static final String CMD_CREATE_FUNDRAISER = "create_fundraiser";
    public static final String CMD_VIEW_FUNDRAISER = "view_fundraiser_progress";
    public static final String CMD_DONATE = "donate";
    public static final String CMD_ADD_COMMENT = "add_comment";
    public static final String CMD_VIEW_COMMENTS = "view_comments";

    // Book Lending Commands
    public static final String CMD_LEND_BOOK = "lend_book";

    // Notifications Types (pushed from server to client over TCP)
    public static final String NOTIF_TYPE = "notification";
}
