package com.course.client.ui.util;

import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLaf;
import com.formdev.flatlaf.FlatLightLaf;

import javax.swing.*;
import java.awt.*;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * UI utility for cross-platform fonts, FlatLaf Light/Dark theming, palette, and dialogs.
 */
public final class UiUtil {
    private static final Logger LOGGER = Logger.getLogger(UiUtil.class.getName());

    private static final String VIETNAMESE_SAMPLE =
            "ÀÁÂÃÈÉÊÌÍÒÓÔÕÙÚÝàáâãèéêìíòóôõùúýĂăĐđĨĩŨũƠơƯư" +
            "ẠạẢảẤấẦầẨẩẪẫẬậẮắẰằẲẳẴẵẶặẸẹẺẻẼẽẾếỀềỂểỄễỆệỈỉỊị" +
            "ỌọỎỏỐốỒồỔổỖỗỘộỚớỜờỞởỠỡỢợỤụỦủỨứỪừỬửỮữỰựỲỳỴỵỶỷỸỹ";

    private static final String UI_FONT_NAME = resolveFontName(
            Font.SANS_SERIF, "Segoe UI", Font.SANS_SERIF, "DejaVu Sans");
    private static final String MONO_FONT_NAME = resolveFontName(
            Font.MONOSPACED, "Consolas", Font.MONOSPACED, "DejaVu Sans Mono");

    public static final Font HEADER_FONT = new Font(UI_FONT_NAME, Font.BOLD, 18);
    public static final Font TITLE_FONT = new Font(UI_FONT_NAME, Font.BOLD, 13);
    public static final Font REGULAR_FONT = new Font(UI_FONT_NAME, Font.PLAIN, 13);
    public static final Font SMALL_FONT = new Font(UI_FONT_NAME, Font.PLAIN, 11);
    public static final Font MONO_FONT = new Font(MONO_FONT_NAME, Font.PLAIN, 12);

    // Campus Identity Palette
    public static final Color COLOR_NAVY = new Color(15, 43, 92);          // #0F2B5C
    public static final Color COLOR_NAVY_DARK = new Color(30, 58, 138);    // #1E3A8A
    public static final Color COLOR_ACCENT = new Color(37, 99, 235);       // #2563EB
    public static final Color COLOR_BG = new Color(248, 250, 252);         // #F8FAFC
    public static final Color COLOR_CARD_BORDER = new Color(226, 232, 240); // #E2E8F0
    public static final Color COLOR_WARNING_AMBER = new Color(217, 119, 6); // #D97706
    public static final Color COLOR_WARNING_BG = new Color(254, 243, 199);  // #FEF3C7
    public static final Color COLOR_SUCCESS_GREEN = new Color(16, 185, 129);// #10B981
    public static final Color COLOR_DANGER_RED = new Color(239, 68, 68);   // #EF4444

    // Backwards-compatible aliases
    public static final Color PRIMARY_COLOR = COLOR_NAVY;
    public static final Color SUCCESS_COLOR = COLOR_SUCCESS_GREEN;
    public static final Color DANGER_COLOR = COLOR_DANGER_RED;
    public static final Color WARNING_COLOR = COLOR_WARNING_AMBER;

    private static volatile boolean darkMode = false;

    private static final Color[] PASTEL_COLORS = new Color[]{
            new Color(224, 242, 254),
            new Color(220, 252, 231),
            new Color(254, 237, 213),
            new Color(243, 232, 255),
            new Color(255, 228, 230),
            new Color(207, 250, 254),
            new Color(254, 249, 195)
    };

    private UiUtil() {
    }

    private static String resolveFontName(String fallback, String... candidates) {
        try {
            Set<String> available = new HashSet<>(Arrays.asList(
                    GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()));
            for (String candidate : candidates) {
                boolean isLogical = Font.SANS_SERIF.equals(candidate) || Font.MONOSPACED.equals(candidate) || Font.SERIF.equals(candidate);
                if (isLogical || available.contains(candidate)) {
                    Font plain = new Font(candidate, Font.PLAIN, 13);
                    Font bold = new Font(candidate, Font.BOLD, 13);
                    if (plain.canDisplayUpTo(VIETNAMESE_SAMPLE) == -1 && bold.canDisplayUpTo(VIETNAMESE_SAMPLE) == -1) {
                        return candidate;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return fallback;
    }

    public static Color getPastelColor(String seed) {
        if (seed == null || seed.isEmpty()) {
            return PASTEL_COLORS[0];
        }
        int hash = Math.abs(seed.hashCode());
        return PASTEL_COLORS[hash % PASTEL_COLORS.length];
    }

    public static void setupLookAndFeel() {
        try {
            if (darkMode) {
                FlatDarkLaf.setup();
            } else {
                FlatLightLaf.setup();
            }
        } catch (Throwable t) {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (Exception e) {
                LOGGER.log(Level.WARNING, "Failed to set system look and feel", e);
            }
        }
        UIManager.put("defaultFont", REGULAR_FONT);
    }

    public static boolean isDarkMode() {
        return darkMode;
    }

    public static void toggleTheme(Window window) {
        darkMode = !darkMode;
        try {
            if (darkMode) {
                FlatDarkLaf.setup();
            } else {
                FlatLightLaf.setup();
            }
            FlatLaf.updateUI();
            if (window != null) {
                SwingUtilities.updateComponentTreeUI(window);
            }
        } catch (Throwable t) {
            LOGGER.log(Level.WARNING, "Failed to switch theme", t);
        }
    }

    public static Color getSurfaceColor() {
        return darkMode ? new Color(43, 45, 48) : Color.WHITE;
    }

    public static Color getBackgroundColor() {
        return darkMode ? new Color(30, 31, 34) : COLOR_BG;
    }

    public static Color getHeadingColor() {
        return darkMode ? new Color(147, 197, 253) : COLOR_NAVY;
    }

    public static Color getBorderColor() {
        return darkMode ? new Color(68, 71, 78) : COLOR_CARD_BORDER;
    }

    public static void showError(Component parent, String message, String title) {
        SwingUtilities.invokeLater(() ->
                JOptionPane.showMessageDialog(parent, message, title, JOptionPane.ERROR_MESSAGE)
        );
    }

    public static void showInfo(Component parent, String message, String title) {
        SwingUtilities.invokeLater(() ->
                JOptionPane.showMessageDialog(parent, message, title, JOptionPane.INFORMATION_MESSAGE)
        );
    }

    public static void showWarning(Component parent, String message, String title) {
        SwingUtilities.invokeLater(() ->
                JOptionPane.showMessageDialog(parent, message, title, JOptionPane.WARNING_MESSAGE)
        );
    }
}
