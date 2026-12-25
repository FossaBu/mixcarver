package mixcarver;
/** Installs ffmpeg the way the app does. Use -Dmixcarver.home=... to keep it away from the real one. */
public final class Install { public static void main(String[] a) throws Exception { Tools.install("ffmpeg", (m, f) -> { }); System.out.println(Tools.find("ffmpeg")); } }
