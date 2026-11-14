package ru.moonlightproject.dev.selene.migration;

import java.util.EnumMap;
import java.util.Map;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.MapMeta;
import org.bukkit.map.MapCanvas;
import org.bukkit.map.MapRenderer;
import org.bukkit.map.MapView;

/**
 * Renders the otpauth:// URI as a QR code onto a single-use map item, so the
 * player can scan it directly in game without a resource pack.
 */
final class QrMap {
    private QrMap() {}

    static ItemStack create(Player player, String otpauthUri) {
        BitMatrix matrix;
        try {
            Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
            hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
            hints.put(EncodeHintType.MARGIN, 2);
            hints.put(EncodeHintType.CHARACTER_SET, "UTF-8");
            matrix = new QRCodeWriter().encode(otpauthUri, BarcodeFormat.QR_CODE, 0, 0, hints);
        } catch (WriterException e) {
            throw new IllegalArgumentException("QR payload cannot be encoded", e);
        }
        MapView view = Bukkit.createMap(player.getWorld());
        view.getRenderers().forEach(view::removeRenderer);
        view.addRenderer(new Renderer(matrix));
        ItemStack map = new ItemStack(Material.FILLED_MAP);
        MapMeta meta = (MapMeta) map.getItemMeta();
        meta.setMapView(view);
        meta.setDisplayName("Selene 2FA QR");
        map.setItemMeta(meta);
        return map;
    }

    private static final class Renderer extends MapRenderer {
        private final BitMatrix matrix;
        private boolean done;

        private Renderer(BitMatrix matrix) {
            this.matrix = matrix;
        }

        @Override
        public void render(MapView view, MapCanvas canvas, Player player) {
            if (done) return;
            done = true;
            int size = Math.max(matrix.getWidth(), matrix.getHeight());
            int scale = Math.max(1, 128 / size);
            int offset = (128 - size * scale) / 2;
            java.awt.Color dark = java.awt.Color.BLACK;
            for (int x = 0; x < 128; x++) {
                for (int y = 0; y < 128; y++) {
                    canvas.setPixelColor(x, y, java.awt.Color.WHITE);
                }
            }
            for (int mx = 0; mx < matrix.getWidth(); mx++) {
                for (int my = 0; my < matrix.getHeight(); my++) {
                    if (!matrix.get(mx, my)) continue;
                    for (int dx = 0; dx < scale; dx++) {
                        for (int dy = 0; dy < scale; dy++) {
                            canvas.setPixelColor(offset + mx * scale + dx, offset + my * scale + dy, dark);
                        }
                    }
                }
            }
        }
    }
}
