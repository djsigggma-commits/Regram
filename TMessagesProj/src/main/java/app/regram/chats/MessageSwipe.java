package app.regram.chats;

/** Stored action IDs are independent of Telegram's double-tap and dialog-list gestures. */
public final class MessageSwipe {
    private MessageSwipe() {}
    public static final int REPLY = 0, MENU = 1, SELECT = 2, OFF = 3;
    public static int action(boolean outgoing) {
        ChatsConfig.ensureLoaded();
        int id = (outgoing ? ChatsConfig.swipeOutgoing : ChatsConfig.swipeIncoming).Int();
        return id >= REPLY && id <= OFF ? id : REPLY;
    }
    public static int distance() {
        ChatsConfig.ensureLoaded();
        int dp = ChatsConfig.swipeDistance.Int();
        return dp >= 40 && dp <= 70 && dp % 10 == 0 ? dp : 50;
    }
}
