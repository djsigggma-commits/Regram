package app.regram.appearance;

import app.regram.chats.ChatsConfig;

/** Values are dp; -1 inherits the existing quick-theme / Telegram radius. */
public final class BubbleShape {
    private BubbleShape() {}
    public static final int MAX_RADIUS = 16, MAX_JOINED = 12;

    public static int override(boolean outgoing) {
        ChatsConfig.ensureLoaded();
        int value = (outgoing ? ChatsConfig.outgoingRadius : ChatsConfig.incomingRadius).Int();
        return value >= 0 && value <= MAX_RADIUS ? value : -1;
    }
    public static int joined() {
        ChatsConfig.ensureLoaded();
        int value = ChatsConfig.joinedRadius.Int();
        return value >= 0 && value <= MAX_JOINED ? value : 6;
    }
    public static int radius(boolean outgoing, int original) {
        int value = override(outgoing);
        return value == -1 ? QuickTheme.bubbleRadius(original) : value;
    }
}
