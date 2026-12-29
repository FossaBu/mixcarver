package mixcarver;
/** Installs the helper programs the way the app does. Use -Dmixcarver.home=... to keep them away from the real ones. */
public final class Install { public static void main(String[] a) throws Exception { for (String n : a.length > 0 ? java.util.List.of(a) : Tools.NAMES) { Tools.install(n, (m, f) -> { }); System.out.println(Tools.find(n)); } } }
