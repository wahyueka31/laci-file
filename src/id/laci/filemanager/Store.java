package id.laci.filemanager;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.io.File;
import java.nio.charset.Charset;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import org.json.JSONArray;
import org.json.JSONObject;

/** Settings + saved FTP servers. Passwords are AES/GCM-encrypted with a
 *  key that never leaves the Android Keystore; only ciphertext is stored. */
public class Store {
    public final SharedPreferences sp;
    private final Context ctx;

    public Store(Context c) {
        ctx = c.getApplicationContext();
        sp = ctx.getSharedPreferences("laci_file", Context.MODE_PRIVATE);
    }

    // ---- generic settings -------------------------------------------------
    public String get(String k, String def) { return sp.getString(k, def); }
    public int getInt(String k, int def) { return sp.getInt(k, def); }
    public boolean getBool(String k, boolean def) { return sp.getBoolean(k, def); }
    public void put(String k, String v) { sp.edit().putString(k, v).apply(); }
    public void putInt(String k, int v) { sp.edit().putInt(k, v).apply(); }
    public void putBool(String k, boolean v) { sp.edit().putBoolean(k, v).apply(); }

    public String lang() { return get("lang", "en"); }
    public int accent() { return getInt("accent", 0xFF2563EB); }
    public boolean dark() { return getBool("dark", false); }
    public String font() { return get("font", "system"); }
    public int fontSize() { return getInt("fontSize", 14); }
    public boolean bold() { return getBool("bold", false); }
    public boolean italic() { return getBool("italic", false); }
    public int zoom() { return getInt("zoom", 100); }
    public int hoverSize() { return getInt("hoverSize", 60); }
    public String hoverIcon() { return get("hoverIcon", "plus"); }
    public boolean showHidden() { return getBool("showHidden", false); }

    public File customIconFile() { return new File(ctx.getFilesDir(), "hover_icon_custom"); }

    public void resetAppearance() {
        sp.edit().remove("accent").remove("dark").remove("font").remove("fontSize")
                .remove("bold").remove("italic").remove("zoom")
                .remove("hoverSize").remove("hoverIcon").apply();
    }

    // ---- FTP servers ------------------------------------------------------
    public static class Server {
        public String id = UUID.randomUUID().toString();
        public String name = "";
        public String host = "";
        public int port = 21;
        public String protocol = "ftps"; // ftp | ftps
        public boolean anonymous = false;
        public String username = "";
        public String passwordEnc = ""; // base64(iv):base64(ciphertext)
        public String initialFolder = "/";
        public boolean passive = true;
        public String encoding = "UTF-8";
        public int timeout = 30;

        JSONObject toJson() throws Exception {
            JSONObject o = new JSONObject();
            o.put("id", id); o.put("name", name); o.put("host", host); o.put("port", port);
            o.put("protocol", protocol); o.put("anonymous", anonymous);
            o.put("username", username); o.put("passwordEnc", passwordEnc);
            o.put("initialFolder", initialFolder); o.put("passive", passive);
            o.put("encoding", encoding); o.put("timeout", timeout);
            return o;
        }
        static Server fromJson(JSONObject o) {
            Server s = new Server();
            s.id = o.optString("id", s.id);
            s.name = o.optString("name", "");
            s.host = o.optString("host", "");
            s.port = o.optInt("port", 21);
            s.protocol = o.optString("protocol", "ftps");
            s.anonymous = o.optBoolean("anonymous", false);
            s.username = o.optString("username", "");
            s.passwordEnc = o.optString("passwordEnc", "");
            s.initialFolder = o.optString("initialFolder", "/");
            s.passive = o.optBoolean("passive", true);
            s.encoding = o.optString("encoding", "UTF-8");
            s.timeout = o.optInt("timeout", 30);
            return s;
        }
        public String label() { return name == null || name.isEmpty() ? host : name; }
    }

    public List<Server> servers() {
        List<Server> out = new ArrayList<Server>();
        try {
            JSONArray a = new JSONArray(sp.getString("servers", "[]"));
            for (int i = 0; i < a.length(); i++) out.add(Server.fromJson(a.getJSONObject(i)));
        } catch (Exception ignored) { }
        return out;
    }

    public Server serverById(String id) {
        if (id == null) return null;
        for (Server s : servers()) if (s.id.equals(id)) return s;
        return null;
    }

    public void saveServer(Server s) {
        List<Server> list = servers();
        boolean replaced = false;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id.equals(s.id)) { list.set(i, s); replaced = true; break; }
        }
        if (!replaced) list.add(s);
        persistServers(list);
    }

    public void deleteServer(String id) {
        List<Server> list = servers();
        for (int i = list.size() - 1; i >= 0; i--) {
            if (list.get(i).id.equals(id)) list.remove(i);
        }
        persistServers(list);
    }

    private void persistServers(List<Server> list) {
        try {
            JSONArray a = new JSONArray();
            for (Server s : list) a.put(s.toJson());
            sp.edit().putString("servers", a.toString()).apply();
        } catch (Exception ignored) { }
    }

    // ---- password encryption (Android Keystore AES/GCM) -------------------
    private SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias("laci_file_key")) {
            return ((KeyStore.SecretKeyEntry) ks.getEntry("laci_file_key", null)).getSecretKey();
        }
        KeyGenerator gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder("laci_file_key",
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build());
        return gen.generateKey();
    }

    public String encrypt(String plain) {
        if (plain == null || plain.isEmpty()) return "";
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, key());
            byte[] iv = c.getIV();
            byte[] ct = c.doFinal(plain.getBytes(Charset.forName("UTF-8")));
            return Base64.encodeToString(iv, Base64.NO_WRAP) + ":"
                    + Base64.encodeToString(ct, Base64.NO_WRAP);
        } catch (Exception e) {
            return "";
        }
    }

    public String decrypt(String enc) {
        if (enc == null || enc.isEmpty()) return "";
        try {
            String[] parts = enc.split(":");
            byte[] iv = Base64.decode(parts[0], Base64.NO_WRAP);
            byte[] ct = Base64.decode(parts[1], Base64.NO_WRAP);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, iv));
            return new String(c.doFinal(ct), Charset.forName("UTF-8"));
        } catch (Exception e) {
            return "";
        }
    }
}
