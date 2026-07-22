package digital.yoit.postit.android;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.util.Base64;
import android.widget.ImageView;

import java.nio.ByteBuffer;
import java.util.Map;

final class ImageTools {
    private ImageTools() {}

    static boolean setPreview(ImageView preview, String dataUrl, boolean animated) {
        try {
            byte[] bytes = bytesFromDataUrl(dataUrl);
            if (bytes == null) return false;
            if (animated && Build.VERSION.SDK_INT >= 28) {
                Drawable drawable = ImageDecoder.decodeDrawable(ImageDecoder.createSource(ByteBuffer.wrap(bytes)));
                preview.setImageDrawable(drawable);
                if (drawable instanceof Animatable) ((Animatable) drawable).start();
                return true;
            }
            Bitmap bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
            if (bitmap == null) return false;
            preview.setImageBitmap(bitmap);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    static byte[] bytesFromDataUrl(String dataUrl) {
        try {
            int comma = dataUrl.indexOf(',');
            if (comma < 0) return null;
            return Base64.decode(dataUrl.substring(comma + 1), Base64.DEFAULT);
        } catch (Exception ignored) {
            return null;
        }
    }

    static boolean isAnimated(Map<String, Object> image) {
        String dataUrl = stringValue(image.get("dataUrl"), "");
        return booleanValue(image.get("animated"), false)
            || "image/gif".equals(image.get("mimeType"))
            || dataUrl.startsWith("data:image/gif");
    }

    static String mimeType(Map<String, Object> image) {
        String mime = stringValue(image.get("mimeType"), "");
        if (!mime.isEmpty()) return mime;
        String dataUrl = stringValue(image.get("dataUrl"), "");
        int colon = dataUrl.indexOf(':');
        int semicolon = dataUrl.indexOf(';');
        return colon >= 0 && semicolon > colon ? dataUrl.substring(colon + 1, semicolon) : "image/webp";
    }

    static String safeFileName(Map<String, Object> image) {
        String name = stringValue(image.get("name"), "yoit-image").replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
        if (name.isEmpty()) name = "yoit-image";
        if (name.matches("(?i).*\\.[a-z0-9]{2,5}$")) return name;
        String mime = mimeType(image);
        if ("image/gif".equals(mime)) return name + ".gif";
        if ("image/png".equals(mime)) return name + ".png";
        if ("image/jpeg".equals(mime)) return name + ".jpg";
        return name + ".webp";
    }

    private static String stringValue(Object value, String fallback) {
        return value instanceof String && !((String) value).isEmpty() ? (String) value : fallback;
    }

    private static boolean booleanValue(Object value, boolean fallback) {
        return value instanceof Boolean ? (Boolean) value : fallback;
    }
}
