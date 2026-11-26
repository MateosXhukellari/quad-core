package al.hackathon.onboarding.ai;

/** Pulls the JSON payload out of an LLM reply (tolerates ```json fences and leading prose). */
public final class JsonOutput {

    private JsonOutput() {
    }

    public static String extract(String text) {
        if (text == null) {
            return "";
        }
        String t = text.strip();
        if (t.startsWith("```")) {
            int firstNl = t.indexOf('\n');
            int lastFence = t.lastIndexOf("```");
            if (firstNl > 0 && lastFence > firstNl) {
                t = t.substring(firstNl + 1, lastFence).strip();
            }
        }
        int obj = t.indexOf('{');
        int arr = t.indexOf('[');
        int start = obj < 0 ? arr : (arr < 0 ? obj : Math.min(obj, arr));
        if (start < 0) {
            return t;
        }
        char close = t.charAt(start) == '{' ? '}' : ']';
        int end = t.lastIndexOf(close);
        return end > start ? t.substring(start, end + 1) : t.substring(start);
    }
}
