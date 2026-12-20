import javax.swing.*;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;

public class Calendar {

    static final class Theme {
        final Color bg, panel, text, muted, accent, accentText, hover, border;

        Theme(String bg, String panel, String text, String muted, String accent,
                String accentText, String hover, String border) {
            this.bg = Color.decode(bg);
            this.panel = Color.decode(panel);
            this.text = Color.decode(text);
            this.muted = Color.decode(muted);
            this.accent = Color.decode(accent);
            this.accentText = Color.decode(accentText);
            this.hover = Color.decode(hover);
            this.border = Color.decode(border);
        }
    }

    static final Theme DARK = new Theme("#14161C", "#1B1E26", "#E8EAF0", "#7C8294",
            "#D4AF5A", "#14161C", "#272B36", "#2C313E");
    static final Theme LIGHT = new Theme("#F4F1EA", "#FFFFFF", "#22252D", "#8B8E98",
            "#B8892B", "#FFFFFF", "#EEE9DE", "#E4DFD3");
    static Theme T = DARK;

    static final String[] CATS = { "Work", "Personal", "Health", "Social" };
    static final Color[] CAT_COLORS = {
            Color.decode("#5B8DEF"), Color.decode("#A98BE8"),
            Color.decode("#4CB782"), Color.decode("#EC775B") };

    private static final Set<String> FAMILIES = new HashSet<String>(Arrays.asList(
            GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()));

    private static Font pick(String[] candidates, String fallback, int style, float size) {
        String f = fallback;
        for (String c : candidates) {
            if (FAMILIES.contains(c)) {
                f = c;
                break;
            }
        }
        return new Font(f, style, 12).deriveFont(size);
    }

    static Font serif(int style, float size) {
        return pick(new String[] { "Georgia", "Palatino Linotype", "Book Antiqua", "Times New Roman" },
                "Serif", style, size);
    }

    static Font sans(int style, float size) {
        return pick(new String[] { "Segoe UI", "SF Pro Text", "Helvetica Neue", "Inter", "Arial" },
                "SansSerif", style, size);
    }

    static Graphics2D aa(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        return g;
    }

    static Color alpha(Color c, int a) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), a);
    }

    static Color mix(Color a, Color b, float t) {
        return new Color(
                Math.round(a.getRed() + (b.getRed() - a.getRed()) * t),
                Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t));
    }

    static String ellipsize(String s, FontMetrics fm, int maxW) {
        if (fm.stringWidth(s) <= maxW)
            return s;
        while (s.length() > 1 && fm.stringWidth(s + "\u2026") > maxW)
            s = s.substring(0, s.length() - 1);
        return s + "\u2026";
    }

    static Cursor hand() {
        return Cursor.getPredefinedCursor(Cursor.HAND_CURSOR);
    }

    static Color[] cols(String... hex) {
        Color[] c = new Color[hex.length];
        for (int i = 0; i < c.length; i++)
            c[i] = Color.decode(hex[i]);
        return c;
    }

    static final class Appt {
        LocalTime time; // null = all day
        String title;
        int cat;

        Appt(LocalTime time, String title, int cat) {
            this.time = time;
            this.title = title;
            this.cat = cat;
        }

        String timeText() {
            return time == null ? "All day" : time.format(DateTimeFormatter.ofPattern("HH:mm"));
        }
    }

    private static final Path FILE = Paths.get(System.getProperty("user.home"), ".season.tsv");
    private static final DateTimeFormatter TIME_IN = DateTimeFormatter.ofPattern("H:mm");

    private final TreeMap<LocalDate, List<Appt>> data = new TreeMap<LocalDate, List<Appt>>();

    static class Surface extends JPanel {
        private final boolean raised;

        Surface(LayoutManager lm, boolean raised) {
            super(lm);
            this.raised = raised;
            setOpaque(false);
        }

        @Override
        protected void paintComponent(Graphics g) {
            g.setColor(raised ? T.panel : T.bg);
            g.fillRect(0, 0, getWidth(), getHeight());
        }
    }

    static class FlatButton extends JButton {
        private boolean hover;
        private final boolean primary;

        FlatButton(String text, boolean primary) {
            super(text);
            this.primary = primary;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setFocusable(false);
            setCursor(hand());
            setFont(sans(Font.BOLD, 13));
            setBorder(new EmptyBorder(8, 16, 8, 16));
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent e) {
                    hover = true;
                    repaint();
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hover = false;
                    repaint();
                }
            });
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = aa(g0);
            int w = getWidth(), h = getHeight();
            if (primary) {
                g.setColor(hover ? mix(T.accent, Color.WHITE, 0.15f) : T.accent);
                g.fillRoundRect(0, 0, w, h, 14, 14);
            } else {
                if (hover) {
                    g.setColor(T.hover);
                    g.fillRoundRect(0, 0, w, h, 14, 14);
                }
                g.setColor(T.border);
                g.drawRoundRect(0, 0, w - 1, h - 1, 14, 14);
            }
            g.setColor(primary ? T.accentText : T.text);
            g.setFont(getFont());
            FontMetrics fm = g.getFontMetrics();
            String s = getText();
            g.drawString(s, (w - fm.stringWidth(s)) / 2, (h + fm.getAscent() - fm.getDescent()) / 2);
            g.dispose();
        }

        @Override
        public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(getFont());
            Insets in = getInsets();
            return new Dimension(fm.stringWidth(getText()) + in.left + in.right, fm.getHeight() + in.top + in.bottom);
        }
    }

    static class RoundField extends JTextField {
        private final String hint;

        RoundField(String hint, int cols) {
            super(cols);
            this.hint = hint;
            setOpaque(false);
            setBorder(new EmptyBorder(9, 12, 9, 12));
            setFont(sans(Font.PLAIN, 14));
            addFocusListener(new FocusAdapter() {
                @Override
                public void focusGained(FocusEvent e) {
                    repaint();
                }

                @Override
                public void focusLost(FocusEvent e) {
                    repaint();
                }
            });
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = aa(g0);
            g.setColor(T.bg);
            g.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
            g.setColor(isFocusOwner() ? T.accent : T.border);
            g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
            g.dispose();
            super.paintComponent(g0);
            if (getText().isEmpty()) {
                Graphics2D h = aa(g0);
                h.setColor(T.muted);
                h.setFont(getFont());
                FontMetrics fm = h.getFontMetrics();
                h.drawString(hint, getInsets().left, (getHeight() + fm.getAscent() - fm.getDescent()) / 2);
                h.dispose();
            }
        }
    }

    static class CatPicker extends JComponent {
        int sel = 0;

        CatPicker() {
            setPreferredSize(new Dimension(4 * 28 + 6, 32));
            setCursor(hand());
            addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    int i = (e.getX() - 4) / 28;
                    if (e.getX() >= 4 && i >= 0 && i < 4) {
                        sel = i;
                        repaint();
                    }
                }
            });
            addMouseMotionListener(new MouseMotionAdapter() {
                @Override
                public void mouseMoved(MouseEvent e) {
                    int i = (e.getX() - 4) / 28;
                    setToolTipText(e.getX() >= 4 && i >= 0 && i < 4 ? CATS[i] : null);
                }
            });
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = aa(g0);
            int cy = getHeight() / 2;
            for (int i = 0; i < 4; i++) {
                int x = 6 + i * 28;
                g.setColor(CAT_COLORS[i]);
                g.fillOval(x, cy - 9, 18, 18);
                if (i == sel) {
                    g.setColor(T.text);
                    g.setStroke(new BasicStroke(2f));
                    g.drawOval(x - 3, cy - 12, 24, 24);
                }
            }
            g.dispose();
        }
    }

    static class CalendarGrid extends JComponent {
        static final int HEAD = 34;
        static final String[] DOW = { "SUN", "MON", "TUE", "WED", "THU", "FRI", "SAT" };
        static final Font NUM = sans(Font.BOLD, 15);
        static final Font SMALL = sans(Font.PLAIN, 11);

        YearMonth month = YearMonth.now();
        LocalDate selected = LocalDate.now();
        private YearMonth oldMonth;
        private LocalDate hover;
        private float progress = 1f;
        private int dir = 1;
        private Timer anim;
        private long lastWheel;

        final Map<LocalDate, List<Appt>> data;
        Consumer<LocalDate> onPick = d -> {
        };
        Runnable onMonthChanged = () -> {
        };
        Runnable onActivate = () -> {
        };

        CalendarGrid(Map<LocalDate, List<Appt>> data) {
            this.data = data;
            setFocusable(true);

            MouseAdapter m = new MouseAdapter() {
                @Override
                public void mouseMoved(MouseEvent e) {
                    LocalDate d = dateAt(e.getPoint());
                    if (!Objects.equals(d, hover)) {
                        hover = d;
                        repaint();
                    }
                    setCursor(d != null ? hand() : Cursor.getDefaultCursor());
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hover = null;
                    repaint();
                }

                @Override
                public void mousePressed(MouseEvent e) {
                    requestFocusInWindow();
                    LocalDate d = dateAt(e.getPoint());
                    if (d == null)
                        return;
                    onPick.accept(d);
                    if (e.getClickCount() == 2)
                        onActivate.run();
                }

                @Override
                public void mouseWheelMoved(MouseWheelEvent e) {
                    long now = System.currentTimeMillis();
                    if (now - lastWheel < 260)
                        return;
                    lastWheel = now;
                    onPick.accept(selected.plusMonths(e.getWheelRotation() > 0 ? 1 : -1));
                }
            };
            addMouseListener(m);
            addMouseMotionListener(m);
            addMouseWheelListener(m);

            bind("LEFT", () -> onPick.accept(selected.minusDays(1)));
            bind("RIGHT", () -> onPick.accept(selected.plusDays(1)));
            bind("UP", () -> onPick.accept(selected.minusDays(7)));
            bind("DOWN", () -> onPick.accept(selected.plusDays(7)));
            bind("PAGE_UP", () -> onPick.accept(selected.minusMonths(1)));
            bind("PAGE_DOWN", () -> onPick.accept(selected.plusMonths(1)));
            bind("HOME", () -> onPick.accept(LocalDate.now()));
            bind("ENTER", () -> onActivate.run());
        }

        private void bind(String key, final Runnable r) {
            getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke(key), key);
            getActionMap().put(key, new AbstractAction() {
                @Override
                public void actionPerformed(ActionEvent e) {
                    r.run();
                }
            });
        }

        void showMonth(YearMonth ym) {
            if (ym.equals(month))
                return;
            dir = ym.isAfter(month) ? 1 : -1;
            oldMonth = month;
            month = ym;
            progress = 0f;
            if (anim != null)
                anim.stop();
            final long start = System.nanoTime();
            anim = new Timer(8, null);
            anim.addActionListener(e -> {
                float t = (System.nanoTime() - start) / 280_000_000f;
                if (t >= 1f) {
                    progress = 1f;
                    oldMonth = null;
                    anim.stop();
                } else
                    progress = t;
                repaint();
            });
            anim.start();
            onMonthChanged.run();
        }

        private static LocalDate gridStart(YearMonth ym) {
            LocalDate first = ym.atDay(1);
            return first.minusDays(first.getDayOfWeek().getValue() % 7);
        }

        private LocalDate dateAt(Point p) {
            if (p.y < HEAD || p.x < 0 || p.x >= getWidth() || p.y >= getHeight())
                return null;
            int col = Math.min(6, (int) (p.x / (getWidth() / 7f)));
            int row = Math.min(5, (int) ((p.y - HEAD) / ((getHeight() - HEAD) / 6f)));
            return gridStart(month).plusDays(row * 7L + col);
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = aa(g0);
            int w = getWidth(), h = getHeight();
            float cw = w / 7f;

            g.setFont(sans(Font.BOLD, 11));
            g.setColor(T.muted);
            FontMetrics fm = g.getFontMetrics();
            for (int i = 0; i < 7; i++) {
                String s = DOW[i];
                g.drawString(s, i * cw + (cw - fm.stringWidth(s)) / 2f, HEAD - 12);
            }

            g.clipRect(0, HEAD, w, h - HEAD);
            if (oldMonth != null) {
                float e = 1f - (1f - progress) * (1f - progress) * (1f - progress);
                int shift = Math.round(w * 0.35f * e);
                Graphics2D a = (Graphics2D) g.create();
                a.translate(-dir * shift, 0);
                a.setComposite(AlphaComposite.SrcOver.derive(1f - e));
                paintMonth(a, oldMonth);
                a.dispose();
                Graphics2D b = (Graphics2D) g.create();
                b.translate(dir * Math.round(w * 0.35f * (1f - e)), 0);
                b.setComposite(AlphaComposite.SrcOver.derive(e));
                paintMonth(b, month);
                b.dispose();
            } else {
                paintMonth(g, month);
            }
            g.dispose();
        }

        private void paintMonth(Graphics2D g, YearMonth ym) {
            LocalDate start = gridStart(ym);
            LocalDate today = LocalDate.now();
            float cw = getWidth() / 7f;
            float ch = (getHeight() - HEAD) / 6f;

            for (int i = 0; i < 42; i++) {
                LocalDate d = start.plusDays(i);
                float x = (i % 7) * cw + 3, y = HEAD + (i / 7) * ch + 3;
                float w = cw - 6, h = ch - 6;
                RoundRectangle2D r = new RoundRectangle2D.Float(x, y, w, h, 16, 16);

                boolean inMonth = YearMonth.from(d).equals(ym);
                boolean sel = d.equals(selected), hov = d.equals(hover), isToday = d.equals(today);
                boolean weekend = d.getDayOfWeek() == DayOfWeek.SATURDAY || d.getDayOfWeek() == DayOfWeek.SUNDAY;

                if (sel) {
                    g.setColor(T.accent);
                    g.fill(r);
                } else if (hov) {
                    g.setColor(T.hover);
                    g.fill(r);
                } else if (inMonth) {
                    g.setColor(T.panel);
                    g.fill(r);
                }

                if (isToday && !sel) {
                    g.setColor(T.accent);
                    g.setStroke(new BasicStroke(1.8f));
                    g.draw(r);
                    g.setStroke(new BasicStroke(1f));
                }

                Color num = sel ? T.accentText
                        : !inMonth ? alpha(T.muted, 100)
                                : weekend ? mix(T.text, T.muted, 0.55f) : T.text;
                g.setFont(NUM);
                g.setColor(num);
                g.drawString(String.valueOf(d.getDayOfMonth()), x + 10, y + 23);

                List<Appt> ev = data.get(d);
                if (ev == null || ev.isEmpty())
                    continue;

                if (h >= 62) {
                    g.setFont(SMALL);
                    FontMetrics fm = g.getFontMetrics();
                    g.setColor(sel ? T.accentText : inMonth ? T.text : alpha(T.muted, 140));
                    g.drawString(ellipsize(ev.get(0).title, fm, (int) w - 20), x + 10, y + 42);
                }
                int shown = Math.min(3, ev.size());
                for (int k = 0; k < shown; k++) {
                    g.setColor(sel ? T.accentText : CAT_COLORS[ev.get(k).cat]);
                    g.fill(new Ellipse2D.Float(x + 10 + k * 11, y + h - 16, 7, 7));
                }
                if (ev.size() > 3) {
                    g.setFont(sans(Font.BOLD, 10));
                    g.setColor(sel ? T.accentText : T.muted);
                    g.drawString("+" + (ev.size() - 3), x + 10 + 3 * 11, y + h - 9);
                }
            }
        }
    }

    static class Scenery extends JComponent {
        private static final float[] KH = { 0f, 5f, 6.5f, 8f, 12f, 16.5f, 18.5f, 20f, 21.5f, 24f };
        private static final Color[] KT = cols("#0A0F2C", "#151B45", "#6B7FC0", "#4C9FEA", "#3C92E6",
                "#5BA3E2", "#5C4B9B", "#2B2766", "#0F1438", "#0A0F2C");
        private static final Color[] KB = cols("#1B2757", "#3B3A6E", "#F8B48C", "#D3EEFF", "#C9E9FF",
                "#FBE3B8", "#FF8A5C", "#B25A7A", "#2A2F66", "#1B2757");

        private static final String[] MONTHS = { "January", "February", "March", "April", "May", "June",
                "July", "August", "September", "October", "November", "December" };
        private static final String[] TITLES = { "Lamplit Village", "Plum Blossom Thaw", "Kite Wind",
                "Cherry Hill", "Windmill Meadow", "Rainy Pond", "Sunflower Skies", "Lantern Festival",
                "Golden Harvest", "Maple Trail", "Misty Geese", "Sky Lantern Night" };
        private static final float[] MOOD = { 17.6f, 7.2f, 10.5f, 9.8f, 13f, 15f, 12.4f, 21.3f, 18.2f, 16.4f, 16.9f,
                22.6f };
        private static final Color[] FAR = cols("#8FA8C8", "#A9B8CC", "#8FB6D9", "#9DB8DC", "#7FB0D8", "#7E96AA",
                "#6FA3D8", "#6F6FA8", "#C9A770", "#B47A5A", "#8E9AA8", "#6F86B0");
        private static final Color[] MID = cols("#6F86A0", "#8FA08F", "#6FA088", "#7FA88A", "#5E9A78", "#5E8070",
                "#4E9A78", "#4A4A80", "#A78B50", "#8E5A42", "#6F7B86", "#4E6488");
        private static final Color[] GND = cols("#DDE6F0", "#B9C9A8", "#7DB35E", "#8CC070", "#5FAF4A", "#4C8F5A",
                "#4FA84A", "#2F5A4A", "#D0A840", "#A8742E", "#7F8F6A", "#E6EEF8");
        private static final Color[] FOL = cols("#2D6A4F", "#F4C6D6", "#6BBF59", "#F6B6CF", "#3FA356", "#3F8F66",
                "#3FA04F", "#2F6A4F", "#D88A30", "#D8502A", "#7A6A58", "#2D6A4F");
        private static final float[] SNOW = { 1f, 0.55f, 0, 0, 0, 0, 0, 0, 0, 0, 0.12f, 1f };
        private static final float[] MIST = { 0.1f, 0.6f, 0.1f, 0.1f, 0f, 0.35f, 0f, 0.05f, 0.05f, 0.1f, 0.75f, 0.1f };
        private static final float[] CLOUDK = { 0.9f, 1f, 1.1f, 1.05f, 1.5f, 1.1f, 1.7f, 0.95f, 1.15f, 1.05f, 1f,
                0.85f };
        private static final boolean[] RAINM = { false, false, false, false, false, true, false, false, false, false,
                false, false };
        private static final int[] PK = { 0, 1, 1, 1, 5, 4, 5, 2, 3, 3, 6, 0 };
        private static final int[] COUNTS = { 70, 26, 22, 26, 90, 22, 0 };
        private static final int[] GRASS = { 0, 0, 6, 6, 4, 6, 5, 6, 3, 6, 7, 0 };
        private static final float[] GRASSH = { 0, 0, 7, 6, 9, 6, 8, 6, 11, 6, 5, 0 };
        private static final Color[] LEAF_AUT = cols("#E8873A", "#C8501F", "#E9B341", "#B83A1E");
        private static final Color[] LEAF_GOLD = cols("#E9B341", "#D98A2B", "#F0CF68");
        private static final Color[] FW = cols("#FF6B6B", "#FFD166", "#6BCBFF", "#B388FF");
        private static final Color[] FLOWERS = cols("#FFFFFF", "#FFD84D", "#FF8FB1", "#B9A2FF", "#FF9A52");
        private static final int PN = 90;
        private static final float[][] BL = new float[90][3];
        static {
            java.util.Random r = new java.util.Random(5);
            for (int i = 0; i < BL.length; i++) {
                double a = r.nextDouble() * Math.PI * 2, d = Math.sqrt(r.nextDouble());
                BL[i][0] = (float) (Math.cos(a) * d);
                BL[i][1] = (float) (Math.sin(a) * d);
                BL[i][2] = r.nextFloat();
            }
        }
        private static final String[] MODES = { "Storybook", "Live time", "Dawn", "Day", "Sunset", "Night" };
        private static final float[] MODE_H = { 0f, 0f, 6.8f, 12.5f, 18.6f, 23f };

        private final java.util.Random rnd = new java.util.Random(11);
        private final Timer timer;
        private float hour, t, shift, shiftTarget, wet, flash, nextFlash = 4f, snowAmt, mistAmt, cloudK;
        private int mode = 0, month;
        private boolean rainFlip;
        private Color foliage, ground, farC, midC;
        private long last = System.nanoTime(), toastUntil;
        private String toast = "";

        private final float[] sx = new float[46], sy = new float[46], sph = new float[46], ssz = new float[46];
        private final float[] cx = new float[6], cyf = new float[6], cs = new float[6], cv = new float[6];
        private final float[] bx = new float[3], byf = new float[3], bv = new float[3], bph = new float[3];
        private final float[] px = new float[PN], py = new float[PN], pv = new float[PN], pph = new float[PN];

        Scenery() {
            setPreferredSize(new Dimension(350, 168));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 168));
            setAlignmentX(LEFT_ALIGNMENT);
            setCursor(hand());
            setToolTipText(
                    "Click: change lighting  \u00B7  Right-click: toggle rain  \u00B7  Move the mouse for parallax");

            for (int i = 0; i < sx.length; i++) {
                sx[i] = rnd.nextFloat();
                sy[i] = rnd.nextFloat();
                sph[i] = rnd.nextFloat() * 6.28f;
                ssz[i] = 0.8f + rnd.nextFloat() * 1.4f;
            }
            for (int i = 0; i < cx.length; i++) {
                cx[i] = rnd.nextFloat() * 350f;
                cyf[i] = 0.08f + rnd.nextFloat() * 0.5f;
                cs[i] = 0.7f + rnd.nextFloat() * 0.7f;
                cv[i] = 4f + rnd.nextFloat() * 9f;
            }
            for (int i = 0; i < bx.length; i++) {
                bx[i] = rnd.nextFloat() * 350f;
                byf[i] = 0.16f + rnd.nextFloat() * 0.22f;
                bv[i] = 18f + rnd.nextFloat() * 14f;
                bph[i] = rnd.nextFloat() * 6.28f;
            }
            month = LocalDate.now().getMonthValue() - 1;
            foliage = FOL[month];
            ground = GND[month];
            farC = FAR[month];
            midC = MID[month];
            snowAmt = SNOW[month];
            mistAmt = MIST[month];
            cloudK = CLOUDK[month];
            hour = MOOD[month];
            wet = RAINM[month] ? 1f : 0f;
            seedParticles();

            timer = new Timer(33, e -> {
                long now = System.nanoTime();
                float dt = Math.min(0.1f, (now - last) / 1e9f);
                last = now;
                advance(dt);
            });
            addHierarchyListener(e -> {
                if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0) {
                    if (isShowing()) {
                        last = System.nanoTime();
                        timer.start();
                    } else
                        timer.stop();
                }
            });
            addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    if (SwingUtilities.isRightMouseButton(e))
                        setRain(!rainOn());
                    else
                        setMode((mode + 1) % MODES.length);
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    shiftTarget = 0f;
                }
            });
            addMouseMotionListener(new MouseMotionAdapter() {
                @Override
                public void mouseMoved(MouseEvent e) {
                    shiftTarget = (e.getX() / (float) Math.max(1, getWidth()) - 0.5f) * 2f;
                }
            });
        }

        void setDate(LocalDate d) {
            int m = d.getMonthValue() - 1;
            if (m != month) {
                month = m;
                rainFlip = false;
                seedParticles();
                showToast(MONTHS[m] + " \u2014 " + TITLES[m]);
            }
        }

        void setMonth(int m) {
            month = m;
            rainFlip = false;
            seedParticles();
        }

        void setMode(int m) {
            mode = m;
            showToast(MODES[m]);
        }

        void setRain(boolean on) {
            rainFlip = on != RAINM[month];
            seedParticles();
            showToast(on ? "Rain" : "Clear skies");
        }

        private boolean rainOn() {
            return RAINM[month] ^ rainFlip;
        }

        private void showToast(String s) {
            toast = s;
            toastUntil = System.currentTimeMillis() + 1800;
        }

        private static float nowHour() {
            LocalTime n = LocalTime.now();
            return n.getHour() + n.getMinute() / 60f;
        }

        private int wd() {
            return Math.max(getWidth(), 350);
        }

        private int ht() {
            return Math.max(getHeight(), 168);
        }

        private int kind() {
            return rainOn() ? 4 : PK[month];
        }

        private void seedParticles() {
            int w = wd(), h = ht();
            for (int i = 0; i < PN; i++) {
                px[i] = rnd.nextFloat() * w;
                py[i] = rnd.nextFloat() * h;
                pv[i] = 0.3f + rnd.nextFloat() * 0.7f;
                pph[i] = rnd.nextFloat() * 6.28f;
            }
        }

        void advance(float dt) {
            t += dt;
            float target = mode == 0 ? MOOD[month] : mode == 1 ? nowHour() : MODE_H[mode];
            float diff = ((target - hour + 36f) % 24f) - 12f;
            hour = (hour + diff * Math.min(1f, dt * 2.5f) + 24f) % 24f;
            float k = Math.min(1f, dt * 1.6f);
            shift += (shiftTarget - shift) * Math.min(1f, dt * 5f);
            wet += ((rainOn() ? 1f : 0f) - wet) * Math.min(1f, dt * 1.5f);
            snowAmt += (SNOW[month] - snowAmt) * k;
            mistAmt += (MIST[month] - mistAmt) * k;
            cloudK += (CLOUDK[month] - cloudK) * k;
            foliage = mix(foliage, FOL[month], k);
            ground = mix(ground, GND[month], k);
            farC = mix(farC, FAR[month], k);
            midC = mix(midC, MID[month], k);

            int w = wd(), h = ht();
            for (int i = 0; i < cx.length; i++) {
                cx[i] += cv[i] * dt * (1f + wet * 2f);
                if (cx[i] > w + 10)
                    cx[i] = -90f * cs[i];
            }
            for (int i = 0; i < bx.length; i++) {
                bx[i] += bv[i] * dt;
                if (bx[i] > w + 20)
                    bx[i] = -20f;
            }

            int kind = kind();
            int n = COUNTS[kind];
            for (int i = 0; i < n; i++) {
                float v = pv[i];
                switch (kind) {
                    case 0:
                        py[i] += (20f + v * 30f) * dt;
                        px[i] += (float) Math.sin(t * 1.2f + pph[i]) * 14f * dt;
                        break;
                    case 1:
                        py[i] += (12f + v * 14f) * dt;
                        px[i] += (float) Math.sin(t * 0.9f + pph[i]) * 22f * dt + 8f * dt;
                        break;
                    case 2:
                        px[i] += (float) Math.cos(t * 0.7f + pph[i]) * 12f * dt;
                        py[i] += (float) Math.sin(t * 0.9f + pph[i] * 1.3f) * 10f * dt
                                + (h * 0.72f - py[i]) * 0.3f * dt;
                        break;
                    case 3:
                        py[i] += (22f + v * 22f) * dt;
                        px[i] += (float) Math.sin(t * 1.6f + pph[i]) * 26f * dt + 10f * dt;
                        break;
                    case 5:
                        py[i] -= (5f + v * 8f) * dt;
                        px[i] += (14f + v * 12f) * dt + (float) Math.sin(t + pph[i]) * 8f * dt;
                        break;
                    default:
                        py[i] += (380f + v * 180f) * dt;
                        px[i] -= (70f + v * 20f) * dt;
                }
                if (kind == 5) {
                    if (py[i] < -10) {
                        py[i] = h + 10f;
                        px[i] = rnd.nextFloat() * w;
                    }
                } else if (py[i] > h + 10) {
                    py[i] = -10f;
                    px[i] = rnd.nextFloat() * w;
                }
                if (px[i] < -12)
                    px[i] = w + 12;
                else if (px[i] > w + 12)
                    px[i] = -12f;
            }

            if (rainOn()) {
                nextFlash -= dt;
                if (nextFlash <= 0f) {
                    flash = 1f;
                    nextFlash = 3f + rnd.nextFloat() * 6f;
                }
            }
            flash = Math.max(0f, flash - dt * 2.2f);
            repaint();
        }

        private static float smooth(float x, float a, float b) {
            float u = Math.max(0f, Math.min(1f, (x - a) / (b - a)));
            return u * u * (3f - 2f * u);
        }

        private static float daylight(float h) {
            return smooth(h, 5.5f, 7.2f) * (1f - smooth(h, 17.6f, 20f));
        }

        private static Color sky(float h, Color[] arr) {
            for (int i = 0; i < KH.length - 1; i++) {
                if (h <= KH[i + 1]) {
                    float u = Math.max(0f, Math.min(1f, (h - KH[i]) / (KH[i + 1] - KH[i])));
                    return mix(arr[i], arr[i + 1], u * u * (3f - 2f * u));
                }
            }
            return arr[arr.length - 1];
        }

        private static String timeName(float h) {
            return h < 5f ? "Night" : h < 7.5f ? "Dawn" : h < 17f ? "Day" : h < 20.5f ? "Sunset" : "Night";
        }

        private static float rolling(double u) {
            return (float) (0.35 * (1.0 - Math.abs(Math.sin(u))) + 0.65 * (0.5 + 0.5 * Math.sin(u)));
        }

        private static float hillY(float x, int h) {
            return h * 0.82f + 7f * (float) Math.sin(x * 0.024 + 0.7) + 5f * (float) Math.sin(x * 0.011 + 2.0);
        }

        private static float frac(double v) {
            return (float) (v - Math.floor(v));
        }

        private static Color dim(Color c, float night, float k) {
            return mix(c, new Color(0x0E1226), night * k);
        }

        private Color layer(Color day, int night, float snowK, float light, Color bot, float tint) {
            Color d = mix(day, new Color(0xE4ECF6), snowK * snowAmt);
            Color n = mix(new Color(night), new Color(0x56669A), snowK * snowAmt);
            Color c = mix(mix(n, d, light), bot, tint);
            return mix(c, new Color(0x4A5163), wet * 0.2f);
        }

        @Override
        protected void paintComponent(Graphics g0) {
            int w = getWidth(), h = getHeight();
            if (w < 20 || h < 20)
                return;
            Graphics2D g = aa(g0);
            g.clip(new RoundRectangle2D.Float(0, 0, w, h, 22, 22));

            float light = daylight(hour), night = 1f - light;
            float hor = h * 0.58f;
            float sh = shift * 22f;
            Color storm = new Color(0x5A6275);
            Color top = mix(sky(hour, KT), mix(storm, new Color(0x151A28), night * 0.7f), wet * 0.55f);
            Color bot = mix(sky(hour, KB), mix(storm, new Color(0x1E2433), night * 0.7f), wet * 0.55f);
            g.setPaint(new GradientPaint(0, 0, top, 0, hor + 14, bot));
            g.fillRect(0, 0, w, h);

            for (int i = 0; i < sx.length; i++) {
                float a = night * (1f - wet)
                        * (0.35f + 0.65f * (0.5f + 0.5f * (float) Math.sin(t * (1.2f + ssz[i]) + sph[i])));
                if (a < 0.03f)
                    continue;
                g.setColor(alpha(Color.WHITE, (int) (a * 255)));
                g.fill(new Ellipse2D.Float(sx[i] * w, sy[i] * hor * 0.9f, ssz[i], ssz[i]));
            }
            if (month == 11 && night > 0.3f && wet < 0.5f)
                aurora(g, w, h, night);

            sun(g, w, hor, light, bot);
            moon(g, w, hor, night);
            clouds(g, hor, light, night, bot);

            if (month == 7 && night > 0.3f)
                fireworks(g, w, h, night);
            if (month == 10)
                geese(g, w, h);
            else if (light > 0.35f && wet < 0.4f && month != 11)
                birds(g, hor, light);
            if (month == 11)
                skyLanterns(g, w, h, night);

            range(g, w, h, hor + 4, h * 0.30f, 0.017f, 0.4f, 0.043f, 1.7f, shift * 6f,
                    layer(farC, 0x1B2352, 0.6f, light, bot, 0.28f));
            range(g, w, h, hor + 24, h * 0.20f, 0.026f, 2.2f, 0.070f, 0.3f, shift * 12f,
                    layer(midC, 0x141B40, 0.4f, light, bot, 0.12f));
            mist(g, w, h, hor + 18, mistAmt * 0.8f, bot, light, 0.0f);

            Path2D.Float hill = new Path2D.Float();
            hill.moveTo(-10, h);
            for (float x = -10; x <= w + 10; x += 6)
                hill.lineTo(x, hillY(x - sh, h));
            hill.lineTo(w + 10, h);
            hill.closePath();
            Color nightGround = mix(new Color(0x0D1430), new Color(0x4A5A8A), snowAmt);
            Color hillCol = mix(mix(nightGround, ground, light), bot, 0.10f);
            g.setColor(hillCol);
            g.fill(hill);
            if (GRASS[month] > 0)
                grass(g, w, h, sh, hillCol, light);

            features(g, w, h, sh, light, night, bot);

            mist(g, w, h, h * 0.80f, mistAmt, bot, light, 1.7f);
            particles(g, night);

            if (flash > 0f) {
                g.setColor(alpha(Color.WHITE, (int) (flash * 110)));
                g.fillRect(0, 0, w, h);
            }

            g.setPaint(new GradientPaint(0, h - 36, alpha(Color.BLACK, 0), 0, h, alpha(Color.BLACK, 130)));
            g.fillRect(0, h - 36, w, 36);
            String label = MONTHS[month] + "  \u00B7  " + TITLES[month]
                    + (mode == 0 ? "" : "  \u00B7  " + timeName(hour) + (mode == 1 ? " (live)" : ""));
            g.setFont(sans(Font.BOLD, 10.5f));
            g.setColor(alpha(Color.BLACK, 130));
            g.drawString(label.toUpperCase(Locale.ENGLISH), 15, h - 11);
            g.setColor(alpha(Color.WHITE, 235));
            g.drawString(label.toUpperCase(Locale.ENGLISH), 14, h - 12);

            long left = toastUntil - System.currentTimeMillis();
            if (left > 0) {
                float a = Math.min(1f, left / 400f);
                g.setFont(serif(Font.BOLD, 16f));
                FontMetrics fm = g.getFontMetrics();
                int tx = (w - fm.stringWidth(toast)) / 2, ty = h / 2 - 12;
                g.setColor(alpha(Color.BLACK, (int) (150 * a)));
                g.drawString(toast, tx + 1, ty + 1);
                g.setColor(alpha(Color.WHITE, (int) (255 * a)));
                g.drawString(toast, tx, ty);
            }

            g.setClip(null);
            g.setColor(T.border);
            g.setStroke(new BasicStroke(1f));
            g.draw(new RoundRectangle2D.Float(0.5f, 0.5f, w - 1, h - 1, 22, 22));
            g.dispose();
        }

        private void sun(Graphics2D g, int w, float hor, float light, Color bot) {
            float p = (hour - 6f) / 12f;
            if (p <= -0.2f || p >= 1.2f)
                return;
            float x = w * (0.12f + 0.76f * p);
            float y = hor - (float) Math.sin(Math.PI * p) * hor * 0.72f;
            float elev = (float) Math.max(0, Math.sin(Math.PI * p));
            Color sc = mix(new Color(0xFF7A3D), new Color(0xFFF0A8), Math.min(1f, elev * 1.8f));
            float a = 1f - wet * 0.8f;
            if (light > 0.45f && wet < 0.6f) { // soft god-rays
                for (int i = 0; i < 3; i++) {
                    double ang = Math.PI / 2 + (i - 1) * 0.45 + Math.sin(t * 0.3 + i) * 0.05;
                    Path2D.Float ray = new Path2D.Float();
                    ray.moveTo(x, y);
                    ray.lineTo(x + Math.cos(ang - 0.06) * 220, y + Math.sin(ang - 0.06) * 220);
                    ray.lineTo(x + Math.cos(ang + 0.06) * 220, y + Math.sin(ang + 0.06) * 220);
                    ray.closePath();
                    g.setColor(alpha(sc, (int) (20 * light * a)));
                    g.fill(ray);
                }
            }
            g.setPaint(new RadialGradientPaint(x, y, 52f, new float[] { 0f, 1f },
                    new Color[] { alpha(sc, (int) (160 * a)), alpha(sc, 0) }));
            g.fill(new Ellipse2D.Float(x - 52, y - 52, 104, 104));
            g.setColor(alpha(sc, (int) (255 * a)));
            g.fill(new Ellipse2D.Float(x - 11, y - 11, 22, 22));
        }

        private void moon(Graphics2D g, int w, float hor, float night) {
            float pm = ((hour - 18f) + 24f) % 24f / 12f;
            if (pm >= 1.12f)
                return;
            float x = w * (0.12f + 0.76f * pm);
            float y = hor - (float) Math.sin(Math.PI * pm) * hor * 0.72f;
            float a = (0.3f + 0.7f * night) * (1f - wet * 0.8f);
            Color mc = new Color(0xDDE6FF);
            g.setPaint(new RadialGradientPaint(x, y, 34f, new float[] { 0f, 1f },
                    new Color[] { alpha(mc, (int) (90 * a)), alpha(mc, 0) }));
            g.fill(new Ellipse2D.Float(x - 34, y - 34, 68, 68));
            Area m = new Area(new Ellipse2D.Float(x - 9, y - 9, 18, 18));
            m.subtract(new Area(new Ellipse2D.Float(x - 3.5f, y - 11.5f, 16, 16)));
            g.setColor(alpha(new Color(0xF4F1DE), (int) (255 * a)));
            g.fill(m);
        }

        private void clouds(Graphics2D g, float hor, float light, float night, Color bot) {
            Color cloud = mix(
                    mix(mix(Color.WHITE, new Color(0x2A3050), night * 0.75f), new Color(0x4A5163), wet * 0.8f), bot,
                    0.28f);
            Color shade = mix(new Color(0x9DB4D8), new Color(0x20264A), night * 0.8f);
            shade = mix(shade, bot, 0.25f);
            for (int i = 0; i < cx.length; i++) {
                float s = cs[i] * cloudK;
                float x = cx[i], y = cyf[i] * hor;
                Area a = new Area(new Ellipse2D.Float(x, y, 28 * s, 20 * s));
                a.add(new Area(new Ellipse2D.Float(x + 14 * s, y - 11 * s, 34 * s, 28 * s)));
                a.add(new Area(new Ellipse2D.Float(x + 36 * s, y - 4 * s, 28 * s, 22 * s)));
                a.add(new Area(new Ellipse2D.Float(x + 26 * s, y - 18 * s, 22 * s, 20 * s)));
                a.add(new Area(new RoundRectangle2D.Float(x + 4 * s, y + 6 * s, 58 * s, 14 * s, 14 * s, 14 * s)));
                g.setColor(alpha(cloud, (int) (232 - night * 60)));
                g.fill(a);
                Graphics2D c2 = (Graphics2D) g.create();
                c2.clip(a);
                c2.setPaint(new GradientPaint(0, y + 2 * s, alpha(shade, 0), 0, y + 20 * s, alpha(shade, 130)));
                c2.fillRect((int) x - 4, (int) (y - 20 * s), (int) (70 * s), (int) (44 * s));
                c2.dispose();
            }
        }

        private void bird(Graphics2D g, float x, float y, float flap, float s) {
            Path2D.Float b = new Path2D.Float();
            b.moveTo(x - 7 * s, y - flap * s);
            b.quadTo(x - 3 * s, y + 1, x, y);
            b.quadTo(x + 3 * s, y + 1, x + 7 * s, y - flap * s);
            g.draw(b);
        }

        private void birds(Graphics2D g, float hor, float light) {
            g.setColor(alpha(new Color(0x2A3550), (int) (200 * light)));
            g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            for (int i = 0; i < bx.length; i++) {
                float y = byf[i] * hor + (float) Math.sin(t * 1.5f + bph[i]) * 6f;
                bird(g, bx[i], y, 2.5f + 3f * (float) Math.sin(t * 10f + bph[i]), 1f);
            }
            g.setStroke(new BasicStroke(1f));
        }

        private void geese(Graphics2D g, int w, int h) {
            g.setColor(alpha(new Color(0x2F3446), 210));
            g.setStroke(new BasicStroke(1.9f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            float lead = ((t * 16f) % (w + 160f)) - 60f;
            for (int i = 0; i < 7; i++) {
                int rank = (i + 1) / 2;
                float side = i == 0 ? 0 : (i % 2 == 1 ? -1 : 1);
                float x = lead - rank * 13f, y = h * 0.26f + side * rank * 7f + (float) Math.sin(t * 0.8f) * 3f;
                bird(g, x, y, 2f + 3.5f * (float) Math.sin(t * 5f + i * 0.5f), 1.25f);
            }
            g.setStroke(new BasicStroke(1f));
        }

        private void aurora(Graphics2D g, int w, int h, float night) {
            Color[] cs2 = { new Color(0x6CF2B0), new Color(0x7AA8FF), new Color(0xB48CFF) };
            for (int b = 0; b < 3; b++) {
                Path2D.Float band = new Path2D.Float();
                for (int x = 0; x <= w; x += 8) {
                    float y = h * (0.12f + 0.06f * b) + 9f * (float) Math.sin(x * 0.02 + t * 0.5 + b * 1.7);
                    if (x == 0)
                        band.moveTo(x, y);
                    else
                        band.lineTo(x, y);
                }
                for (int x = w; x >= 0; x -= 8) {
                    float y = h * (0.12f + 0.06f * b) + 9f * (float) Math.sin(x * 0.02 + t * 0.5 + b * 1.7) + 26f;
                    band.lineTo(x, y);
                }
                band.closePath();
                float y0 = h * (0.12f + 0.06f * b) - 10f;
                g.setPaint(new GradientPaint(0, y0, alpha(cs2[b], (int) (70 * night)), 0, y0 + 44, alpha(cs2[b], 0)));
                g.fill(band);
            }
        }

        private void fireworks(Graphics2D g, int w, int h, float night) {
            for (int b = 0; b < 3; b++) {
                float tt = t + b * 1.4f;
                float period = 4.2f;
                int n = (int) Math.floor(tt / period);
                float age = tt - n * period;
                if (age > 1.9f)
                    continue;
                float seed = n * 7.31f + b * 3.1f;
                float x = w * (0.15f + 0.7f * frac(Math.sin(seed) * 43758.5453));
                float y = h * (0.10f + 0.20f * frac(Math.sin(seed * 1.7) * 24634.6345));
                Color c = FW[(n + b) % FW.length];
                float r = 50f * (1f - (float) Math.exp(-age * 3.2f));
                float fade = Math.max(0f, 1f - age / 1.9f) * night;
                if (age < 0.4f) {
                    g.setPaint(new RadialGradientPaint(x, y, 30f, new float[] { 0f, 1f },
                            new Color[] { alpha(Color.WHITE, (int) (150 * (1f - age / 0.4f))), alpha(c, 0) }));
                    g.fill(new Ellipse2D.Float(x - 30, y - 30, 60, 60));
                }
                for (int i = 0; i < 26; i++) {
                    double ang = i * (Math.PI * 2 / 26);
                    float sx2 = x + (float) Math.cos(ang) * r, sy2 = y + (float) Math.sin(ang) * r + age * age * 14f;
                    g.setColor(alpha(c, (int) (255 * fade)));
                    float sz = 1.2f + 2f * fade;
                    g.fill(new Ellipse2D.Float(sx2 - sz / 2, sy2 - sz / 2, sz, sz));
                }
            }
        }

        private void paperLantern(Graphics2D g, float x, float y, float s, float glow) {
            g.setPaint(new RadialGradientPaint(x, y, 16f * s, new float[] { 0f, 1f },
                    new Color[] { alpha(new Color(0xFFB347), (int) (130 * glow)), alpha(new Color(0xFFB347), 0) }));
            g.fill(new Ellipse2D.Float(x - 16 * s, y - 16 * s, 32 * s, 32 * s));
            g.setColor(new Color(0xE2553B));
            g.fill(new Ellipse2D.Float(x - 5 * s, y - 6 * s, 10 * s, 12 * s));
            g.setColor(alpha(new Color(0x7A1E14), 150));
            g.setStroke(new BasicStroke(0.8f));
            g.draw(new Line2D.Float(x - 5 * s, y, x + 5 * s, y));
            g.setColor(new Color(0x3A2A20));
            g.fill(new Rectangle2D.Float(x - 2.5f * s, y - 8 * s, 5 * s, 2.5f * s));
            g.fill(new Rectangle2D.Float(x - 2.5f * s, y + 5.5f * s, 5 * s, 2.5f * s));
        }

        private void skyLanterns(Graphics2D g, int w, int h, float night) {
            for (int i = 0; i < 10; i++) {
                float speed = 0.035f + 0.03f * frac(i * 0.37);
                float ph = (t * speed + i * 0.11f) % 1f;
                float x = w * (0.10f + 0.80f * frac(i * 0.618034)) + (float) Math.sin(t * 0.8f + i) * 6f + ph * 12f;
                float y = h * 0.86f - ph * h * 0.98f;
                float a = (0.35f + 0.65f * night) * (0.8f + 0.2f * (float) Math.sin(t * 5f + i));
                g.setPaint(new RadialGradientPaint(x, y, 14f, new float[] { 0f, 1f },
                        new Color[] { alpha(new Color(0xFFC66B), (int) (120 * a)), alpha(new Color(0xFFC66B), 0) }));
                g.fill(new Ellipse2D.Float(x - 14, y - 14, 28, 28));
                g.setColor(alpha(new Color(0xFFD98A), (int) (255 * Math.min(1f, a))));
                g.fill(new RoundRectangle2D.Float(x - 3, y - 4, 6, 8, 2, 2));
            }
        }

        private void range(Graphics2D g, int w, int h, float base, float amp, float f1, float p1,
                float f2, float p2, float sh, Color c) {
            Path2D.Float path = new Path2D.Float();
            path.moveTo(-40, h);
            for (float x = -40; x <= w + 40; x += 5) {
                float u = x - sh;
                float v = 0.62f * rolling(u * f1 + p1) + 0.38f * rolling(u * f2 + p2);
                path.lineTo(x, base - amp * v);
            }
            path.lineTo(w + 40, h);
            path.closePath();
            g.setColor(c);
            g.fill(path);
        }

        private void mist(Graphics2D g, int w, int h, float y, float amt, Color bot, float light, float speed) {
            if (amt < 0.02f)
                return;
            Color c = mix(Color.WHITE, bot, 0.35f);
            c = mix(c, new Color(0x2A3050), (1f - light) * 0.7f);
            for (int i = 0; i < 3; i++) {
                float x = w * (0.2f + 0.3f * i) + (float) Math.sin(t * 0.15 + i * 2 + speed) * 40f - shift * 10f;
                g.setPaint(new RadialGradientPaint(x, y + i * 4, w * 0.5f, new float[] { 0f, 1f },
                        new Color[] { alpha(c, (int) (90 * amt)), alpha(c, 0) }));
                g.fill(new Ellipse2D.Float(x - w * 0.5f, y - 14 + i * 4, w, 30));
            }
        }

        private void grass(Graphics2D g, int w, int h, float sh, Color base, float light) {
            int step = GRASS[month];
            float bh = GRASSH[month];
            Color c = mix(base, month == 8 ? new Color(0xFFE9A0) : new Color(0xD8F5A8), 0.28f * light);
            g.setColor(alpha(c, 230));
            g.setStroke(new BasicStroke(1.3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            for (float x = -8; x <= w + 8; x += step) {
                float y = hillY(x - sh, h) + 3f + frac(x * 12.9898) * (h - hillY(x - sh, h)) * 0.0f;
                float gust = (float) Math.sin(t * 0.6 + x * 0.015) * 0.5f + 0.5f;
                float lean = (float) Math.sin(t * 1.8 + x * 0.09) * 2.2f + gust * 3.5f;
                float hh = bh * (0.7f + 0.6f * frac(x * 7.13));
                Path2D.Float blade = new Path2D.Float();
                blade.moveTo(x, y);
                blade.quadTo(x + lean * 0.4f, y - hh * 0.6f, x + lean, y - hh);
                g.draw(blade);
            }
            g.setStroke(new BasicStroke(1f));
        }

        private void pine(Graphics2D g, float x, float gy, float s, float sway, Color c) {
            g.setColor(new Color(0x5A3E2B));
            g.fill(new Rectangle2D.Float(x - 2 * s, gy - 8 * s, 4 * s, 9 * s));
            for (int k = 0; k < 3; k++) {
                float yb = gy - 6 * s - k * 12 * s;
                float hw = (15 - k * 3.5f) * s;
                float tip = sway * (k + 1) / 3f;
                Path2D.Float tri = new Path2D.Float();
                tri.moveTo(x - hw, yb);
                tri.lineTo(x + tip, yb - 17 * s);
                tri.lineTo(x + hw, yb);
                tri.closePath();
                g.setColor(c);
                g.fill(tri);
                if (snowAmt > 0.05f) {
                    Path2D.Float cap = new Path2D.Float();
                    cap.moveTo(x + tip * 0.5f - hw * 0.5f, yb - 8.5f * s);
                    cap.lineTo(x + tip, yb - 17 * s);
                    cap.lineTo(x + tip * 0.5f + hw * 0.5f, yb - 8.5f * s);
                    cap.closePath();
                    g.setColor(alpha(Color.WHITE, (int) (235 * snowAmt)));
                    g.fill(cap);
                }
            }
        }

        private void blob(Graphics2D g, float x, float gy, float s, float sway, Color c, Color c2) {
            g.setColor(new Color(0x5A3E2B));
            g.fill(new Rectangle2D.Float(x - 2 * s, gy - 16 * s, 4 * s, 17 * s));
            g.setColor(c);
            g.fill(new Ellipse2D.Float(x - 13 * s + sway, gy - 38 * s, 26 * s, 24 * s));
            g.fill(new Ellipse2D.Float(x - 19 * s + sway * 0.6f, gy - 28 * s, 20 * s, 18 * s));
            g.fill(new Ellipse2D.Float(x - 1 * s + sway * 0.6f, gy - 29 * s, 20 * s, 18 * s));
            g.setColor(c2);
            g.fill(new Ellipse2D.Float(x - 8 * s + sway, gy - 36 * s, 12 * s, 9 * s));
            g.fill(new Ellipse2D.Float(x + 4 * s + sway * 0.6f, gy - 27 * s, 10 * s, 8 * s));
            g.fill(new Ellipse2D.Float(x - 15 * s + sway * 0.6f, gy - 25 * s, 9 * s, 7 * s));
        }

        private void blossomTree(Graphics2D g, float x, float gy, float s, Color c, int count, float sway,
                float night) {
            g.setColor(dim(new Color(0x6B4A3A), night, 0.6f));
            g.setStroke(new BasicStroke(4 * s, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(new Line2D.Float(x, gy, x + sway * 0.2f, gy - 26 * s));
            g.setStroke(new BasicStroke(2 * s, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(new Line2D.Float(x, gy - 16 * s, x - 14 * s, gy - 32 * s));
            g.draw(new Line2D.Float(x, gy - 20 * s, x + 14 * s, gy - 34 * s));
            g.setStroke(new BasicStroke(1f));
            float ccx = x + sway, ccy = gy - 36 * s;
            Color lite = mix(c, Color.WHITE, 0.45f);
            for (int i = 0; i < count && i < BL.length; i++) {
                float r = (3.2f + BL[i][2] * 2.6f) * s;
                float bx2 = ccx + BL[i][0] * 30 * s, by2 = ccy + BL[i][1] * 22 * s;
                g.setColor(alpha(i % 2 == 0 ? c : lite, 235));
                g.fill(new Ellipse2D.Float(bx2 - r, by2 - r, 2 * r, 2 * r));
            }
        }

        private void branch(Graphics2D g, float x, float y, float len, double ang, int depth, float sway) {
            if (depth == 0 || len < 3f)
                return;
            float x2 = x + (float) Math.cos(ang) * len, y2 = y - (float) Math.sin(ang) * len;
            g.setStroke(new BasicStroke(Math.max(0.8f, depth * 0.9f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(new Line2D.Float(x, y, x2, y2));
            branch(g, x2, y2, len * 0.72f, ang + 0.5 + sway * 0.02, depth - 1, sway);
            branch(g, x2, y2, len * 0.72f, ang - 0.45 + sway * 0.02, depth - 1, sway);
        }

        private void house(Graphics2D g, float x, float gy, float s, float night, int roofHex, boolean smoke) {
            AffineTransform old = g.getTransform();
            g.translate(x, gy);
            g.scale(s, s);
            float top = -20f;
            g.setColor(dim(new Color(0x6B4A3A), night, 0.7f));
            g.fill(new Rectangle2D.Float(8, top - 19, 6, 14));
            if (smoke) {
                for (int k = 0; k < 5; k++) {
                    float ph = (t * 0.35f + k * 0.2f) % 1f;
                    float sx2 = 11 + (float) Math.sin(ph * 6f + k) * 4f + ph * 9f;
                    float sy2 = top - 20 - ph * 30f;
                    float r = 2f + ph * 5f;
                    g.setColor(alpha(mix(new Color(0xE8E8EE), new Color(0x6A7088), night * 0.6f),
                            (int) ((1f - ph) * 150)));
                    g.fill(new Ellipse2D.Float(sx2 - r, sy2 - r, r * 2, r * 2));
                }
            }
            g.setColor(dim(new Color(0xD9B48A), night, 0.7f));
            g.fill(new Rectangle2D.Float(-17, top, 34, 22));
            Path2D.Float roof = new Path2D.Float();
            roof.moveTo(-23, top + 1);
            roof.lineTo(0, top - 17);
            roof.lineTo(23, top + 1);
            roof.closePath();
            g.setColor(dim(new Color(roofHex), night, 0.7f));
            g.fill(roof);
            if (snowAmt > 0.05f) {
                Path2D.Float sn = new Path2D.Float();
                sn.moveTo(-14, top - 5);
                sn.lineTo(0, top - 17);
                sn.lineTo(14, top - 5);
                sn.closePath();
                g.setColor(alpha(Color.WHITE, (int) (235 * snowAmt)));
                g.fill(sn);
            }
            g.setColor(dim(new Color(0x5A3A24), night, 0.8f));
            g.fill(new Rectangle2D.Float(4, top + 10, 8, 12));
            float glow = Math.min(1f, night * 1.4f);
            if (glow > 0.05f) {
                g.setPaint(new RadialGradientPaint(-6, top + 11, 24f, new float[] { 0f, 1f },
                        new Color[] { alpha(new Color(0xFFD27A), (int) (130 * glow)), alpha(new Color(0xFFD27A), 0) }));
                g.fill(new Ellipse2D.Float(-30, top - 13, 48, 48));
            }
            g.setColor(mix(new Color(0x9CB8D0), new Color(0xFFD27A), glow));
            g.fill(new Rectangle2D.Float(-11, top + 7, 9, 8));
            g.setColor(alpha(new Color(0x5A3A24), 200));
            g.fill(new Rectangle2D.Float(-7, top + 7, 1, 8));
            g.setTransform(old);
        }

        private void lamp(Graphics2D g, float x, float gy, float night) {
            g.setColor(dim(new Color(0x3A3A48), night, 0.5f));
            g.fill(new Rectangle2D.Float(x - 1, gy - 22, 2, 23));
            float glow = 0.35f + 0.65f * night;
            g.setPaint(new RadialGradientPaint(x, gy - 23, 14f, new float[] { 0f, 1f },
                    new Color[] { alpha(new Color(0xFFD27A), (int) (140 * glow)), alpha(new Color(0xFFD27A), 0) }));
            g.fill(new Ellipse2D.Float(x - 14, gy - 37, 28, 28));
            g.setColor(mix(new Color(0xFFE8A8), new Color(0xFFF6D0), glow));
            g.fill(new Ellipse2D.Float(x - 2.5f, gy - 26, 5, 6));
        }

        private void windmill(Graphics2D g, float x, float gy, float s, float night) {
            Path2D.Float tower = new Path2D.Float();
            tower.moveTo(x - 7 * s, gy);
            tower.lineTo(x + 7 * s, gy);
            tower.lineTo(x + 4 * s, gy - 34 * s);
            tower.lineTo(x - 4 * s, gy - 34 * s);
            tower.closePath();
            g.setColor(dim(new Color(0xEDE3CF), night, 0.7f));
            g.fill(tower);
            g.setColor(dim(new Color(0xB5543A), night, 0.7f));
            Path2D.Float cap = new Path2D.Float();
            cap.moveTo(x - 6 * s, gy - 33 * s);
            cap.lineTo(x, gy - 43 * s);
            cap.lineTo(x + 6 * s, gy - 33 * s);
            cap.closePath();
            g.fill(cap);
            g.setColor(dim(new Color(0x7A5A44), night, 0.7f));
            g.fill(new Rectangle2D.Float(x - 2 * s, gy - 9 * s, 4 * s, 9 * s));
            AffineTransform old = g.getTransform();
            g.translate(x, gy - 34 * s);
            g.rotate(t * 0.9);
            for (int k = 0; k < 4; k++) {
                g.setColor(dim(new Color(0xF5EFE0), night, 0.6f));
                g.fill(new Rectangle2D.Float(2 * s, -2.2f * s, 24 * s, 4.4f * s));
                g.setColor(alpha(new Color(0x7A5A44), 160));
                g.draw(new Line2D.Float(2 * s, 0, 26 * s, 0));
                g.rotate(Math.PI / 2);
            }
            g.setTransform(old);
            g.setColor(dim(new Color(0x7A5A44), night, 0.5f));
            g.fill(new Ellipse2D.Float(x - 2 * s, gy - 36 * s, 4 * s, 4 * s));
        }

        private void kite(Graphics2D g, int w, int h, float sh) {
            float ax = w * 0.52f + sh, ay = hillY(w * 0.52f, h);
            float kx = w * 0.68f + (float) Math.sin(t * 0.6) * 18f, ky = h * 0.22f + (float) Math.sin(t * 0.9) * 8f;
            g.setColor(alpha(Color.WHITE, 200));
            g.setStroke(new BasicStroke(0.8f));
            Path2D.Float str = new Path2D.Float();
            str.moveTo(ax, ay);
            str.quadTo((ax + kx) / 2f + 14f, (ay + ky) / 2f + 22f, kx, ky + 9);
            g.draw(str);
            AffineTransform old = g.getTransform();
            g.translate(kx, ky);
            g.rotate(Math.sin(t * 0.9) * 0.18);
            Path2D.Float d = new Path2D.Float();
            d.moveTo(0, -11);
            d.lineTo(8, 0);
            d.lineTo(0, 11);
            d.lineTo(-8, 0);
            d.closePath();
            g.setColor(new Color(0xE8523B));
            g.fill(d);
            g.setColor(new Color(0xFFE08A));
            Path2D.Float d2 = new Path2D.Float();
            d2.moveTo(0, -11);
            d2.lineTo(8, 0);
            d2.lineTo(0, 0);
            d2.closePath();
            g.fill(d2);
            for (int i = 0; i < 4; i++) {
                float bx2 = (float) Math.sin(t * 2 + i) * 3f + i * 1.5f, by2 = 14 + i * 6;
                g.setColor(i % 2 == 0 ? new Color(0xFFFFFF) : new Color(0xFF8FB1));
                g.fill(new Rectangle2D.Float(bx2 - 2, by2 - 1.5f, 4, 3));
            }
            g.setTransform(old);
        }

        private void biplane(Graphics2D g, int w, int h) {
            float x = -40f + ((t * 24f) % (w + 80f));
            float y = h * 0.30f + (float) Math.sin(t * 1.3) * 5f;
            AffineTransform old = g.getTransform();
            g.translate(x, y);
            g.rotate(Math.cos(t * 1.3) * 0.08);
            g.setColor(new Color(0xC84B3A));
            g.fill(new Ellipse2D.Float(-12, -3.5f, 24, 7));
            Path2D.Float tail = new Path2D.Float();
            tail.moveTo(-10, -1);
            tail.lineTo(-17, -7);
            tail.lineTo(-13, 1);
            tail.closePath();
            g.fill(tail);
            g.setColor(new Color(0xF3E6C8));
            g.fill(new RoundRectangle2D.Float(-9, -10, 19, 3, 2, 2));
            g.fill(new RoundRectangle2D.Float(-8, 3, 17, 3, 2, 2));
            g.setColor(alpha(new Color(0x6B4A3A), 200));
            g.draw(new Line2D.Float(-4, -7, -4, 3));
            g.draw(new Line2D.Float(5, -7, 5, 3));
            g.setColor(new Color(0xF0C8A0));
            g.fill(new Ellipse2D.Float(-2, -7, 4.5f, 4.5f));
            float pr = 10f * Math.abs((float) Math.sin(t * 40f));
            g.setColor(alpha(Color.DARK_GRAY, 150));
            g.fill(new Ellipse2D.Float(11, -pr / 2f, 1.5f, pr));
            g.setTransform(old);
        }

        private void sunflowers(Graphics2D g, int w, int h, float sh, float night) {
            for (int i = 0; i < 10; i++) {
                float fx = 0.30f + 0.65f * frac(i * 0.618 + 0.13);
                float x = fx * w + sh, gy = hillY(fx * w, h) + 4f + 12f * frac(i * 0.37);
                float hh = 16f + 10f * frac(i * 0.71);
                float lean = (float) Math.sin(t * 1.4 + i) * 1.5f;
                g.setColor(dim(new Color(0x3C7D3A), night, 0.7f));
                g.setStroke(new BasicStroke(1.6f));
                g.draw(new Line2D.Float(x, gy, x + lean, gy - hh));
                float hx = x + lean, hy = gy - hh;
                g.setColor(dim(new Color(0xF7C531), night, 0.6f));
                for (int p = 0; p < 9; p++) {
                    double a = p * Math.PI * 2 / 9;
                    g.fill(new Ellipse2D.Float(hx + (float) Math.cos(a) * 5.2f - 2.2f,
                            hy + (float) Math.sin(a) * 5.2f - 2.2f, 4.4f, 4.4f));
                }
                g.setColor(dim(new Color(0x6B4423), night, 0.5f));
                g.fill(new Ellipse2D.Float(hx - 3f, hy - 3f, 6f, 6f));
            }
            g.setStroke(new BasicStroke(1f));
        }

        private void wildflowers(Graphics2D g, int w, int h, float sh, int count, float night) {
            for (int i = 0; i < count && i < BL.length; i++) {
                float fx = 0.5f + 0.5f * BL[i][0];
                float gy = hillY(fx * w, h);
                float x = fx * w + sh, y = gy + 5f + BL[i][2] * (h - gy - 12f);
                float sw = (float) Math.sin(t * 2 + i) * 0.8f;
                g.setColor(dim(FLOWERS[i % FLOWERS.length], night, 0.6f));
                g.fill(new Ellipse2D.Float(x + sw - 1.8f, y - 1.8f, 3.6f, 3.6f));
                g.setColor(alpha(new Color(0xFFD84D), 255));
                g.fill(new Ellipse2D.Float(x + sw - 0.6f, y - 0.6f, 1.2f, 1.2f));
            }
        }

        private void hydrangea(Graphics2D g, float x, float gy, float s, float night) {
            g.setColor(dim(new Color(0x3F8F5A), night, 0.7f));
            g.fill(new Ellipse2D.Float(x - 16 * s, gy - 16 * s, 32 * s, 20 * s));
            Color[] cl = { new Color(0x6C8EF0), new Color(0x9B7CE0), new Color(0xE48AC0), new Color(0x7FB4F5) };
            for (int i = 0; i < 16; i++) {
                float fx = x + BL[i][0] * 14 * s, fy = gy - 10 * s + BL[i][1] * 7 * s;
                g.setColor(dim(cl[i % 4], night, 0.6f));
                g.fill(new Ellipse2D.Float(fx - 3 * s, fy - 3 * s, 6 * s, 6 * s));
            }
        }

        private void pond(Graphics2D g, int w, int h, float sh, float night, Color bot) {
            float x0 = w * 0.14f + sh * 0.6f, wd = w * 0.72f, y0 = h * 0.86f, ph = h * 0.11f;
            Ellipse2D.Float pond = new Ellipse2D.Float(x0, y0, wd, ph * 2);
            g.setPaint(new GradientPaint(0, y0, mix(bot, new Color(0x6FB5B0), 0.5f), 0, y0 + ph * 2,
                    mix(new Color(0x2F6F78), new Color(0x0E1A2A), night * 0.8f)));
            g.fill(pond);
            Graphics2D c = (Graphics2D) g.create();
            c.clip(pond);
            for (int i = 0; i < 8; i++) { // ripples
                float p = (t * 0.7f + i * 0.37f) % 1f;
                float rx = 2f + p * 16f;
                float x = x0 + wd * (0.1f + 0.8f * frac(i * 0.731)), y = y0 + ph * (0.5f + 1.2f * frac(i * 0.411));
                c.setColor(alpha(Color.WHITE, (int) ((1f - p) * (wet > 0.3f ? 150 : 60))));
                c.setStroke(new BasicStroke(1f));
                c.draw(new Ellipse2D.Float(x - rx, y - rx * 0.35f, rx * 2, rx * 0.7f));
            }
            for (int i = 0; i < 6; i++) { // lily pads
                float x = x0 + wd * (0.12f + 0.76f * frac(i * 0.37 + 0.2)),
                        y = y0 + ph * (0.7f + 1.0f * frac(i * 0.53));
                c.setColor(dim(new Color(0x4E9A5A), night, 0.6f));
                c.fill(new Ellipse2D.Float(x - 7, y - 2.5f, 14, 5));
                if (i % 3 == 0) {
                    c.setColor(dim(new Color(0xFF9EC4), night, 0.5f));
                    c.fill(new Ellipse2D.Float(x - 2.5f, y - 5f, 5, 5));
                }
            }
            c.dispose();
            for (int i = 0; i < 6; i++) { // reeds
                float x = (i < 3 ? x0 + 4 + i * 5 : x0 + wd - 4 - (i - 3) * 5);
                float lean = (float) Math.sin(t * 1.5 + i) * 2f;
                g.setColor(dim(new Color(0x3C7D3A), night, 0.7f));
                g.setStroke(new BasicStroke(1.2f));
                g.draw(new Line2D.Float(x, y0 + ph * 1.2f, x + lean, y0 + ph * 1.2f - 20 - (i % 3) * 4));
                g.setColor(dim(new Color(0x7A4A2A), night, 0.6f));
                g.fill(new Ellipse2D.Float(x + lean - 1.2f, y0 + ph * 1.2f - 26 - (i % 3) * 4, 2.4f, 6f));
            }
            g.setStroke(new BasicStroke(1f));
        }

        private void river(Graphics2D g, int w, int h, float night) {
            float y0 = h * 0.86f;
            g.setPaint(new GradientPaint(0, y0, mix(new Color(0x2B4A7A), new Color(0x0E1636), night), 0, h,
                    new Color(0x0A1030)));
            g.fill(new Rectangle2D.Float(0, y0, w, h - y0));
            for (int i = 0; i < 12; i++) {
                float y = y0 + 3 + i * (h - y0) / 12f;
                float x = ((i * 53f + t * (8f + i)) % (w + 40)) - 20;
                g.setColor(alpha(new Color(0xFFD9A0), (int) (40 + 30 * night)));
                g.fill(new RoundRectangle2D.Float(x, y, 22 + (i % 3) * 8, 1.4f, 1.4f, 1.4f));
            }
        }

        private void lanternString(Graphics2D g, int w, int h, float night) {
            for (int strand = 0; strand < 2; strand++) {
                float y0 = h * (0.12f + 0.05f * strand), y1 = h * (0.17f - 0.02f * strand);
                Path2D.Float rope = new Path2D.Float();
                for (int i = 0; i <= 40; i++) {
                    float u = i / 40f;
                    float x = -4 + (w + 8) * u, y = y0 + (y1 - y0) * u + 16f * 4f * u * (1f - u);
                    if (i == 0)
                        rope.moveTo(x, y);
                    else
                        rope.lineTo(x, y);
                }
                g.setColor(alpha(new Color(0x2A1A14), 200));
                g.setStroke(new BasicStroke(1f));
                g.draw(rope);
                for (int i = 1; i < 12; i++) {
                    float u = i / 12f + strand * 0.04f;
                    float x = -4 + (w + 8) * u + (float) Math.sin(t * 1.5 + i + strand) * 1.2f;
                    float y = y0 + (y1 - y0) * u + 16f * 4f * u * (1f - u) + 6f;
                    paperLantern(g, x, y, 0.85f, 0.35f + 0.65f * night);
                }
            }
        }

        private void poles(Graphics2D g, int w, int h, float sh, float night) {
            float[] fx = { 0.12f, 0.64f };
            g.setColor(dim(new Color(0x4A3A30), night, 0.6f));
            for (float f : fx) {
                float x = f * w + sh, gy = hillY(f * w, h);
                g.setStroke(new BasicStroke(2f));
                g.draw(new Line2D.Float(x, gy, x, gy - 46));
                g.setStroke(new BasicStroke(1.6f));
                g.draw(new Line2D.Float(x - 8, gy - 42, x + 8, gy - 42));
            }
            g.setColor(alpha(new Color(0x2A2A30), 190));
            g.setStroke(new BasicStroke(0.9f));
            float xa = fx[0] * w + sh, xb = fx[1] * w + sh;
            float ya = hillY(fx[0] * w, h) - 42, yb = hillY(fx[1] * w, h) - 42;
            for (int k = -1; k <= 1; k += 2) {
                Path2D.Float wire = new Path2D.Float();
                wire.moveTo(-10, ya + 8);
                wire.quadTo((-10 + xa) / 2f, ya + 12, xa + 8 * k, ya);
                wire.quadTo((xa + xb) / 2f, Math.max(ya, yb) + 14, xb + 8 * k, yb);
                wire.quadTo((xb + w) / 2f, yb + 12, w + 10, yb + 6);
                g.draw(wire);
            }
            g.setStroke(new BasicStroke(1f));
        }

        private void dragonflies(Graphics2D g, int w, int h) {
            for (int i = 0; i < 3; i++) {
                float x = w * (0.3f + 0.4f * (float) Math.sin(t * 0.4 + i * 2)) + (float) Math.sin(t * 3 + i) * 6f;
                float y = h * (0.50f + 0.07f * i) + (float) Math.cos(t * 0.7 + i * 1.3) * 10f;
                g.setColor(alpha(new Color(0xB5432E), 230));
                g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.draw(new Line2D.Float(x - 5, y, x + 4, y));
                float flap = 0.4f + 0.6f * Math.abs((float) Math.sin(t * 30 + i));
                g.setColor(alpha(Color.WHITE, 170));
                g.fill(new Ellipse2D.Float(x - 1, y - 5 * flap, 5, 3));
                g.fill(new Ellipse2D.Float(x - 1, y + 2 * flap, 5, 3));
            }
            g.setStroke(new BasicStroke(1f));
        }

        private void path(Graphics2D g, int w, int h, float sh, float light) {
            float cxp = w * 0.5f + sh * 0.6f;
            float ty = hillY(cxp - sh, h) + 3f;
            Path2D.Float p = new Path2D.Float();
            p.moveTo(cxp - 40, h);
            p.quadTo(cxp - 12, h * 0.90f, cxp - 4, ty);
            p.lineTo(cxp + 5, ty);
            p.quadTo(cxp + 24, h * 0.90f, cxp + 46, h);
            p.closePath();
            g.setColor(alpha(mix(new Color(0x4A3A30), new Color(0xE8D3A0), light), 200));
            g.fill(p);
        }

        private void features(Graphics2D g, int w, int h, float sh, float light, float night, Color bot) {
            float sway = (float) Math.sin(t * 1.2f) * 1.5f;
            Color fol = mix(foliage, new Color(0x0B1A24), night * 0.75f);
            Color fol2 = mix(fol, Color.WHITE, 0.18f);
            switch (month) {
                case 0:
                    pine(g, w * 0.06f + sh, hillY(w * 0.06f, h) + 2, 0.9f, sway, fol);
                    house(g, w * 0.22f + sh, hillY(w * 0.22f, h), 0.9f, night, 0xB9503A, true);
                    lamp(g, w * 0.36f + sh, hillY(w * 0.36f, h), night);
                    house(g, w * 0.52f + sh, hillY(w * 0.52f, h), 1.0f, night, 0x4F6FA8, true);
                    lamp(g, w * 0.66f + sh, hillY(w * 0.66f, h), night);
                    house(g, w * 0.80f + sh, hillY(w * 0.80f, h), 0.85f, night, 0xC9892E, true);
                    pine(g, w * 0.95f + sh, hillY(w * 0.95f, h) + 2, 1.0f, sway, fol);
                    break;
                case 1:
                    for (int i = 0; i < 6; i++) {
                        float fx = 0.1f + 0.8f * frac(i * 0.43 + 0.1);
                        g.setColor(alpha(Color.WHITE, (int) (230 * snowAmt)));
                        g.fill(new Ellipse2D.Float(fx * w + sh - 16, hillY(fx * w, h) + 4, 34, 6));
                    }
                    house(g, w * 0.56f + sh, hillY(w * 0.56f, h), 0.7f, night, 0x7A8CC0, true);
                    blossomTree(g, w * 0.28f + sh, hillY(w * 0.28f, h) + 2, 1.15f, dim(foliage, night, 0.6f), 34, sway,
                            night);
                    blossomTree(g, w * 0.80f + sh, hillY(w * 0.80f, h) + 2, 0.8f, dim(foliage, night, 0.6f), 24, sway,
                            night);
                    break;
                case 2:
                    wildflowers(g, w, h, sh, 40, night);
                    house(g, w * 0.20f + sh, hillY(w * 0.20f, h), 0.8f, night, 0x4C8C7A, true);
                    blob(g, w * 0.90f + sh, hillY(w * 0.90f, h) + 2, 0.9f, sway, fol, fol2);
                    kite(g, w, h, sh);
                    break;
                case 3:
                    blossomTree(g, w * 0.28f + sh, hillY(w * 0.28f, h) + 2, 1.4f, dim(foliage, night, 0.6f), 88, sway,
                            night);
                    house(g, w * 0.68f + sh, hillY(w * 0.68f, h), 0.9f, night, 0xB9503A, true);
                    blossomTree(g, w * 0.93f + sh, hillY(w * 0.93f, h) + 2, 0.7f, dim(foliage, night, 0.6f), 40, sway,
                            night);
                    break;
                case 4:
                    wildflowers(g, w, h, sh, 60, night);
                    blob(g, w * 0.14f + sh, hillY(w * 0.14f, h) + 2, 0.9f, sway, fol, fol2);
                    windmill(g, w * 0.70f + sh, hillY(w * 0.70f, h) + 1, 1.0f, night);
                    blob(g, w * 0.92f + sh, hillY(w * 0.92f, h) + 2, 0.65f, sway, fol, fol2);
                    break;
                case 5:
                    pond(g, w, h, sh, night, bot);
                    house(g, w * 0.50f + sh, hillY(w * 0.50f, h) - 2, 0.75f, night, 0x5C7FB0, true);
                    hydrangea(g, w * 0.07f + sh, hillY(w * 0.07f, h) + 8, 1.1f, night);
                    hydrangea(g, w * 0.93f + sh, hillY(w * 0.93f, h) + 8, 1.0f, night);
                    break;
                case 6:
                    house(g, w * 0.18f + sh, hillY(w * 0.18f, h), 0.9f, night, 0x5E8FB8, false);
                    blob(g, w * 0.92f + sh, hillY(w * 0.92f, h) + 2, 0.8f, sway, fol, fol2);
                    sunflowers(g, w, h, sh, night);
                    biplane(g, w, h);
                    break;
                case 7:
                    river(g, w, h, night);
                    house(g, w * 0.50f + sh, hillY(w * 0.50f, h), 0.9f, night, 0x8A3B2F, true);
                    lamp(g, w * 0.28f + sh, hillY(w * 0.28f, h), night);
                    lamp(g, w * 0.74f + sh, hillY(w * 0.74f, h), night);
                    lanternString(g, w, h, night);
                    break;
                case 8:
                    poles(g, w, h, sh, night);
                    house(g, w * 0.24f + sh, hillY(w * 0.24f, h), 0.85f, night, 0xA0432F, true);
                    blob(g, w * 0.88f + sh, hillY(w * 0.88f, h) + 2, 1.0f, sway, fol, fol2);
                    dragonflies(g, w, h);
                    break;
                case 9:
                    path(g, w, h, sh, light);
                    Color[] ml = { mix(new Color(0xD8502A), new Color(0x1A0E16), night * 0.7f),
                            mix(new Color(0xE8873A), new Color(0x1A0E16), night * 0.7f),
                            mix(new Color(0xE9B341), new Color(0x1A0E16), night * 0.7f),
                            mix(new Color(0xB83A1E), new Color(0x1A0E16), night * 0.7f) };
                    house(g, w * 0.62f + sh, hillY(w * 0.62f, h) - 1, 0.7f, night, 0x8A3B2F, true);
                    blob(g, w * 0.12f + sh, hillY(w * 0.12f, h) + 2, 1.1f, sway, ml[0], ml[2]);
                    blob(g, w * 0.30f + sh, hillY(w * 0.30f, h) + 2, 0.8f, sway, ml[1], ml[3]);
                    blob(g, w * 0.80f + sh, hillY(w * 0.80f, h) + 2, 1.0f, sway, ml[3], ml[1]);
                    blob(g, w * 0.93f + sh, hillY(w * 0.93f, h) + 2, 0.75f, sway, ml[0], ml[2]);
                    break;
                case 10:
                    poles(g, w, h, sh, night);
                    g.setColor(dim(new Color(0x4A3A30), night, 0.6f));
                    branch(g, w * 0.17f + sh, hillY(w * 0.17f, h) + 2, 13f, Math.PI / 2, 4, sway);
                    branch(g, w * 0.84f + sh, hillY(w * 0.84f, h) + 2, 11f, Math.PI / 2, 4, sway);
                    g.setStroke(new BasicStroke(1f));
                    house(g, w * 0.46f + sh, hillY(w * 0.46f, h), 0.85f, night, 0x5C6B8A, true);
                    break;
                default:
                    for (int i = 0; i < 2; i++) {
                        pine(g, w * (0.08f + 0.04f * i) + sh, hillY(w * 0.08f, h) + 2, 1.0f - 0.3f * i, sway, fol);
                    }
                    house(g, w * 0.50f + sh, hillY(w * 0.50f, h), 1.0f, night, 0xA0432F, true);
                    pine(g, w * 0.80f + sh, hillY(w * 0.80f, h) + 2, 0.8f, sway, fol);
                    pine(g, w * 0.92f + sh, hillY(w * 0.92f, h) + 2, 1.2f, sway, fol);
                    pine(g, w * 0.70f + sh, hillY(w * 0.70f, h) + 2, 0.6f, sway, fol);
            }
        }

        private void particles(Graphics2D g, float night) {
            int kind = kind();
            int n = COUNTS[kind];
            AffineTransform old = g.getTransform();
            Color[] leaves = month == 8 ? LEAF_GOLD : LEAF_AUT;
            for (int i = 0; i < n; i++) {
                float x = px[i], y = py[i];
                switch (kind) {
                    case 0:
                        g.setColor(alpha(Color.WHITE, 225));
                        float sz = 1.4f + pv[i] * 2f;
                        g.fill(new Ellipse2D.Float(x, y, sz, sz));
                        break;
                    case 1:
                        g.translate(x, y);
                        g.rotate(t * 2f + pph[i]);
                        g.setColor(alpha(new Color(0xF7B6D2), 230));
                        g.fill(new Ellipse2D.Float(-2.5f, -1.5f, 5f, 3f));
                        g.setTransform(old);
                        break;
                    case 2: {
                        float a = (0.25f + 0.75f * night) * (0.5f + 0.5f * (float) Math.sin(t * 3f + pph[i]));
                        g.setColor(alpha(new Color(0xFFF08A), (int) (70 * a)));
                        g.fill(new Ellipse2D.Float(x - 6, y - 6, 12, 12));
                        g.setColor(alpha(new Color(0xFFF08A), (int) (255 * a)));
                        g.fill(new Ellipse2D.Float(x - 1.8f, y - 1.8f, 3.6f, 3.6f));
                        break;
                    }
                    case 3:
                        g.translate(x, y);
                        g.rotate(t * 2.5f + pph[i]);
                        g.setColor(alpha(leaves[i % leaves.length], 235));
                        g.fill(new Rectangle2D.Float(-3.5f, -2f, 7f, 4f));
                        g.setTransform(old);
                        break;
                    case 5:
                        g.setColor(alpha(Color.WHITE, 45));
                        g.fill(new Ellipse2D.Float(x - 3.5f, y - 3.5f, 7, 7));
                        g.setColor(alpha(Color.WHITE, 220));
                        g.fill(new Ellipse2D.Float(x - 1, y - 1, 2, 2));
                        break;
                    default:
                        g.setColor(alpha(new Color(0xC3D4EA), 140));
                        g.setStroke(new BasicStroke(1f));
                        g.draw(new Line2D.Float(x, y, x + 1.8f, y - 10f));
                }
            }
        }
    }

    private JFrame frame;
    private CalendarGrid grid;
    private Scenery scenery;
    private JComponent title;
    private JLabel dowLabel, dateLabel, subLabel, hintLabel, emptyUpcoming;
    private JList<Appt> list;
    private DefaultListModel<Appt> model;
    private RoundField titleField, timeField;
    private CatPicker picker;
    private JPanel upcoming;
    private boolean dark = true;
    private final List<Runnable> hooks = new ArrayList<Runnable>();

    public Calendar() {
        load();
        build();
        select(LocalDate.now());
        frame.setVisible(true);
        grid.requestFocusInWindow();
    }

    private JLabel label(Font f, final int kind) {
        final JLabel l = new JLabel(" ");
        l.setFont(f);
        Runnable r = () -> l.setForeground(kind == 0 ? T.text : kind == 1 ? T.muted : T.accent);
        r.run();
        hooks.add(r);
        return l;
    }

    private JPanel transparent(LayoutManager lm) {
        JPanel p = new JPanel(lm);
        p.setOpaque(false);
        return p;
    }

    private void build() {
        frame = new JFrame("Calendar");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        grid = new CalendarGrid(data);
        grid.onPick = this::select;
        grid.onMonthChanged = () -> title.repaint();
        grid.onActivate = () -> titleField.requestFocusInWindow();

        title = new JComponent() {
            @Override
            protected void paintComponent(Graphics g0) {
                Graphics2D g = aa(g0);
                YearMonth m = grid.month;
                String mo = m.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH);
                g.setFont(serif(Font.BOLD, 36));
                g.setColor(T.text);
                g.drawString(mo, 0, 42);
                int w = g.getFontMetrics().stringWidth(mo);
                g.setFont(serif(Font.PLAIN, 36));
                g.setColor(T.accent);
                g.drawString(" " + m.getYear(), w, 42);
                g.dispose();
            }
        };
        title.setPreferredSize(new Dimension(380, 56));

        final FlatButton prev = new FlatButton("\u2039", false);
        final FlatButton next = new FlatButton("\u203A", false);
        FlatButton today = new FlatButton("Today", false);
        final FlatButton mode = new FlatButton("Light", false);
        prev.setFont(sans(Font.BOLD, 18));
        next.setFont(sans(Font.BOLD, 18));
        prev.addActionListener(e -> select(grid.selected.minusMonths(1)));
        next.addActionListener(e -> select(grid.selected.plusMonths(1)));
        today.addActionListener(e -> select(LocalDate.now()));
        mode.addActionListener(e -> {
            dark = !dark;
            T = dark ? DARK : LIGHT;
            mode.setText(dark ? "Light" : "Dark");
            applyTheme();
        });

        JPanel buttons = transparent(new FlowLayout(FlowLayout.RIGHT, 8, 8));
        buttons.add(mode);
        buttons.add(prev);
        buttons.add(today);
        buttons.add(next);

        JPanel header = transparent(new BorderLayout());
        header.add(title, BorderLayout.WEST);
        header.add(buttons, BorderLayout.EAST);

        JPanel left = transparent(new BorderLayout(0, 10));
        left.setBorder(new EmptyBorder(24, 32, 28, 24));
        left.add(header, BorderLayout.NORTH);
        left.add(grid, BorderLayout.CENTER);

        Surface side = new Surface(new BorderLayout(0, 14), true) {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                g.setColor(T.border);
                g.drawLine(0, 0, 0, getHeight());
            }
        };
        side.setBorder(new EmptyBorder(28, 26, 22, 26));
        side.setPreferredSize(new Dimension(350, 10));

        dowLabel = label(sans(Font.BOLD, 12), 2);
        dateLabel = label(serif(Font.BOLD, 32), 0);
        subLabel = label(sans(Font.PLAIN, 13), 1);
        scenery = new Scenery();
        JPanel head = transparent(null);
        head.setLayout(new BoxLayout(head, BoxLayout.Y_AXIS));
        head.add(scenery);
        head.add(Box.createVerticalStrut(14));
        head.add(dowLabel);
        head.add(Box.createVerticalStrut(2));
        head.add(dateLabel);
        head.add(Box.createVerticalStrut(2));
        head.add(subLabel);

        model = new DefaultListModel<Appt>();
        list = new JList<Appt>(model) {
            @Override
            protected void paintComponent(Graphics g0) {
                super.paintComponent(g0);
                if (getModel().getSize() == 0) {
                    Graphics2D g = aa(g0);
                    g.setFont(sans(Font.ITALIC, 13));
                    g.setColor(T.muted);
                    FontMetrics fm = g.getFontMetrics();
                    String s = "Nothing planned. Enjoy the quiet.";
                    g.drawString(s, (getWidth() - fm.stringWidth(s)) / 2, 40);
                    g.dispose();
                }
            }
        };
        list.setOpaque(false);
        list.setFixedCellHeight(56);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(new ApptRenderer());
        list.setCursor(hand());
        list.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                int i = list.locationToIndex(e.getPoint());
                if (i < 0 || !list.getCellBounds(i, i).contains(e.getPoint()))
                    return;
                Appt a = model.get(i);
                if (e.getX() > list.getWidth() - 36)
                    removeAppt(a);
                else if (e.getClickCount() == 2)
                    editAppt(a);
            }
        });
        list.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke("DELETE"), "del");
        list.getActionMap().put("del", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                Appt a = list.getSelectedValue();
                if (a != null)
                    removeAppt(a);
            }
        });
        JScrollPane scroll = new JScrollPane(list);
        scroll.setBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.getVerticalScrollBar().setUnitIncrement(16);

        titleField = new RoundField("Add an event\u2026", 10);
        timeField = new RoundField("HH:mm", 4);
        picker = new CatPicker();
        FlatButton add = new FlatButton("Add", true);
        add.addActionListener(e -> addAppt());
        titleField.addActionListener(e -> addAppt());
        timeField.addActionListener(e -> addAppt());
        titleField.getInputMap().put(KeyStroke.getKeyStroke("ESCAPE"), "esc");
        titleField.getActionMap().put("esc", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                grid.requestFocusInWindow();
            }
        });

        hintLabel = label(sans(Font.PLAIN, 12), 1);
        hintLabel.setText("Tip: double-click an event to edit it");

        JPanel form = transparent(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 0, 4, 6);
        c.fill = GridBagConstraints.HORIZONTAL;
        c.gridx = 0;
        c.gridy = 0;
        c.gridwidth = 3;
        c.weightx = 1;
        c.insets = new Insets(4, 0, 4, 0);
        form.add(titleField, c);
        c.gridwidth = 1;
        c.gridy = 1;
        c.weightx = 0;
        c.insets = new Insets(4, 0, 4, 8);
        form.add(timeField, c);
        c.gridx = 1;
        c.weightx = 1;
        form.add(picker, c);
        c.gridx = 2;
        c.weightx = 0;
        c.insets = new Insets(4, 0, 4, 0);
        form.add(add, c);
        c.gridx = 0;
        c.gridy = 2;
        c.gridwidth = 3;
        form.add(hintLabel, c);

        JLabel upTitle = label(sans(Font.BOLD, 12), 1);
        upTitle.setText("COMING UP");
        emptyUpcoming = label(sans(Font.ITALIC, 12), 1);
        emptyUpcoming.setText("Nothing on the horizon");
        upcoming = transparent(null);
        upcoming.setLayout(new BoxLayout(upcoming, BoxLayout.Y_AXIS));
        JPanel upWrap = transparent(new BorderLayout(0, 6));
        upWrap.add(upTitle, BorderLayout.NORTH);
        upWrap.add(upcoming, BorderLayout.CENTER);

        JPanel bottom = transparent(new BorderLayout(0, 14));
        bottom.add(form, BorderLayout.NORTH);
        bottom.add(upWrap, BorderLayout.CENTER);

        side.add(head, BorderLayout.NORTH);
        side.add(scroll, BorderLayout.CENTER);
        side.add(bottom, BorderLayout.SOUTH);

        Surface content = new Surface(new BorderLayout(), false);
        content.add(left, BorderLayout.CENTER);
        content.add(side, BorderLayout.EAST);
        frame.setContentPane(content);
        frame.setSize(1120, 740);
        frame.setMinimumSize(new Dimension(960, 660));
        frame.setLocationRelativeTo(null);
        applyTheme();
    }

    private void applyTheme() {
        for (Runnable r : hooks)
            r.run();
        for (JTextField f : new JTextField[] { titleField, timeField }) {
            f.setForeground(T.text);
            f.setCaretColor(T.text);
        }
        frame.getContentPane().repaint();
    }

    private void select(LocalDate d) {
        grid.selected = d;
        scenery.setDate(d);
        grid.showMonth(YearMonth.from(d));
        refreshSide();
        grid.repaint();
    }

    private void refreshSide() {
        LocalDate d = grid.selected;
        List<Appt> day = data.get(d);
        int n = day == null ? 0 : day.size();

        dowLabel.setText(d.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH).toUpperCase(Locale.ENGLISH));
        dateLabel.setText(d.format(DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH)));
        long diff = ChronoUnit.DAYS.between(LocalDate.now(), d);
        String rel = diff == 0 ? "Today"
                : diff == 1 ? "Tomorrow"
                        : diff == -1 ? "Yesterday"
                                : diff > 0 ? "In " + diff + " days" : (-diff) + " days ago";
        subLabel.setText(rel + "  \u00B7  " + (n == 0 ? "nothing planned" : n + (n == 1 ? " event" : " events")));

        model.clear();
        if (day != null)
            for (Appt a : day)
                model.addElement(a);

        upcoming.removeAll();
        int count = 0;
        outer: for (Map.Entry<LocalDate, List<Appt>> en : data.tailMap(LocalDate.now(), true).entrySet()) {
            for (Appt a : en.getValue()) {
                upcoming.add(new UpcomingRow(en.getKey(), a));
                if (++count >= 4)
                    break outer;
            }
        }
        if (count == 0)
            upcoming.add(emptyUpcoming);
        upcoming.revalidate();
        upcoming.repaint();
    }

    private void addAppt() {
        String t = titleField.getText().trim();
        if (t.isEmpty()) {
            titleField.requestFocusInWindow();
            return;
        }
        LocalTime time = null;
        String ts = timeField.getText().trim();
        if (!ts.isEmpty()) {
            try {
                time = LocalTime.parse(ts, TIME_IN);
            } catch (DateTimeParseException ex) {
                hintLabel.setText("Time should look like 9:30 or 14:00");
                timeField.requestFocusInWindow();
                return;
            }
        }
        hintLabel.setText("Tip: double-click an event to edit it");
        List<Appt> day = data.computeIfAbsent(grid.selected, k -> new ArrayList<Appt>());
        day.add(new Appt(time, t, picker.sel));
        day.sort(Comparator.comparing((Appt a) -> a.time == null ? LocalTime.MIN : a.time));
        titleField.setText("");
        timeField.setText("");
        save();
        refreshSide();
        grid.repaint();
        titleField.requestFocusInWindow();
    }

    private void editAppt(Appt a) {
        titleField.setText(a.title);
        timeField.setText(a.time == null ? "" : a.time.format(TIME_IN));
        picker.sel = a.cat;
        picker.repaint();
        removeAppt(a);
        titleField.requestFocusInWindow();
        titleField.selectAll();
    }

    private void removeAppt(Appt a) {
        LocalDate d = grid.selected;
        List<Appt> day = data.get(d);
        if (day != null) {
            day.remove(a);
            if (day.isEmpty())
                data.remove(d);
        }
        save();
        refreshSide();
        grid.repaint();
    }

    private void load() {
        try {
            if (!Files.exists(FILE)) {
                seed();
                return;
            }
            for (String line : Files.readAllLines(FILE, StandardCharsets.UTF_8)) {
                String[] p = line.split("\t", 4);
                if (p.length < 4)
                    continue;
                try {
                    LocalDate d = LocalDate.parse(p[0]);
                    LocalTime t = p[1].equals("-") ? null : LocalTime.parse(p[1]);
                    int c = Math.max(0, Math.min(3, Integer.parseInt(p[2])));
                    data.computeIfAbsent(d, k -> new ArrayList<Appt>()).add(new Appt(t, p[3], c));
                } catch (RuntimeException ignored) {
                }
            }
        } catch (IOException ignored) {
        }
    }

    private void save() {
        List<String> lines = new ArrayList<String>();
        for (Map.Entry<LocalDate, List<Appt>> en : data.entrySet()) {
            for (Appt a : en.getValue()) {
                lines.add(en.getKey() + "\t" + (a.time == null ? "-" : a.time.toString()) + "\t"
                        + a.cat + "\t" + a.title.replace('\t', ' ').replace('\n', ' '));
            }
        }
        try {
            Files.write(FILE, lines, StandardCharsets.UTF_8);
        } catch (IOException ignored) {
        }
    }

    private void seed() {
        LocalDate t = LocalDate.now();
        put(t, LocalTime.of(10, 0), "Team standup", 0);
        put(t, LocalTime.of(19, 30), "Dinner with Priya", 3);
        put(t.plusDays(2), LocalTime.of(9, 0), "Dentist", 2);
        put(t.plusDays(5), null, "Finish reading Siddhartha", 1);
    }

    private void put(LocalDate d, LocalTime t, String title, int cat) {
        data.computeIfAbsent(d, k -> new ArrayList<Appt>()).add(new Appt(t, title, cat));
    }

    private static class ApptRenderer extends JComponent implements ListCellRenderer<Appt> {
        private Appt a;
        private boolean sel;

        @Override
        public Component getListCellRendererComponent(JList<? extends Appt> l, Appt v,
                int i, boolean s, boolean f) {
            a = v;
            sel = s;
            return this;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(10, 56);
        }

        @Override
        protected void paintComponent(Graphics g0) {
            if (a == null)
                return;
            Graphics2D g = aa(g0);
            int w = getWidth(), h = getHeight();
            g.setColor(sel ? T.hover : T.bg);
            g.fillRoundRect(0, 3, w, h - 6, 14, 14);
            g.setColor(CAT_COLORS[a.cat]);
            g.fillRoundRect(0, 3, 5, h - 6, 5, 5);

            g.setFont(sans(Font.BOLD, 14));
            FontMetrics fm = g.getFontMetrics();
            g.setColor(T.text);
            g.drawString(ellipsize(a.title, fm, w - 70), 18, 26);

            g.setFont(sans(Font.PLAIN, 12));
            g.setColor(T.muted);
            g.drawString(a.timeText() + "  \u00B7  " + CATS[a.cat], 18, 43);

            g.setFont(sans(Font.PLAIN, 18));
            g.setColor(T.muted);
            g.drawString("\u00D7", w - 24, h / 2 + 6);
            g.dispose();
        }
    }

    private class UpcomingRow extends JComponent {
        private final LocalDate date;
        private final Appt appt;
        private boolean hov;

        UpcomingRow(LocalDate date, Appt appt) {
            this.date = date;
            this.appt = appt;
            setPreferredSize(new Dimension(10, 28));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 28));
            setCursor(hand());
            addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    select(UpcomingRow.this.date);
                }

                @Override
                public void mouseEntered(MouseEvent e) {
                    hov = true;
                    repaint();
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hov = false;
                    repaint();
                }
            });
        }

        @Override
        protected void paintComponent(Graphics g0) {
            Graphics2D g = aa(g0);
            int h = getHeight();
            if (hov) {
                g.setColor(T.hover);
                g.fillRoundRect(0, 1, getWidth(), h - 2, 10, 10);
            }
            g.setColor(CAT_COLORS[appt.cat]);
            g.fillOval(8, h / 2 - 3, 7, 7);

            g.setFont(sans(Font.PLAIN, 12));
            FontMetrics fm = g.getFontMetrics();
            String when = date.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH))
                    + (appt.time == null ? "" : " " + appt.timeText());
            int base = (h + fm.getAscent() - fm.getDescent()) / 2;
            g.setColor(T.muted);
            g.drawString(when, 24, base);
            int x = 24 + fm.stringWidth(when) + 10;
            g.setColor(T.text);
            g.drawString(ellipsize(appt.title, fm, getWidth() - x - 6), x, base);
            g.dispose();
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new Calendar());
    }
}