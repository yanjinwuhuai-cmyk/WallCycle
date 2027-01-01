package app.shijing.wall;

// Separate Android component: it can coexist with the old frozen lock wallpaper.
// Android 14+ tells each Engine exactly which display surface it is rendering to.
public final class DesktopLive extends Live {
    @Override boolean homeOnly(){return true;}
}
