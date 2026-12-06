import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.function.IntConsumer;

public class AsciiStudio {

    static final String[][] RAMPS = {
            {"Подробный, 70 символов", " .'`^\",:;Il!i><~+_-?][}{1)(|\\/tfjrxnuvczXYUJCLQ0OZmwqpdbkhao*#MW&8%B@$"},
            {"Классика .:-=+*#%@", " .:-=+*#%@"},
            {"Блоки ░▒▓█", " ░▒▓█"},
            {"Двоичный 01", " 01"},
            {"Свой набор", null}
    };
    static final String[] MODES = {"Матрица", "Цвета фото", "Белый", "Бумага"};
    static final Set<String> VIDEO = Set.of("mp4", "mov", "mkv", "webm", "avi", "gif", "m4v");

    static class Settings {
        int cols = 140, bright = 0, contrast = 10, fontSize = 12, mode = 0;
        boolean invert = false, autoBg = true;
        String ramp = RAMPS[0][1];
        float zoom = 1;
        Boolean fixedFlip;

        static float median(float[] ls, boolean paper) {
            int[] hist = new int[101];
            for (float l : ls) hist[Math.round((paper ? 1 - l : l) * 100)]++;
            int acc = 0, med = 0;
            for (; med < 100; med++) if ((acc += hist[med]) * 2 >= ls.length) break;
            return med / 100f;
        }

        float median(BufferedImage img) {
            int w = Math.min(cols, img.getWidth()), h = Math.max(1, img.getHeight() * w / img.getWidth() / 2);
            BufferedImage small = downscale(img, w, h);
            float k = (100 + contrast) / 100f, b = bright / 100f;
            float[] ls = new float[w * h];
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int p = small.getRGB(x, y);
                    float l = (0.299f * ((p >> 16) & 255) + 0.587f * ((p >> 8) & 255) + 0.114f * (p & 255)) / 255f;
                    l = Math.min(1, Math.max(0, (l - 0.5f) * k + 0.5f + b));
                    ls[y * w + x] = invert ? 1 - l : l;
                }
            }
            return median(ls, mode == 3);
        }

        Settings copy() {
            Settings s = new Settings();
            s.cols = cols; s.bright = bright; s.contrast = contrast; s.fontSize = fontSize;
            s.mode = mode; s.invert = invert; s.ramp = ramp; s.autoBg = autoBg;
            return s;
        }

        BufferedImage render(BufferedImage img, StringBuilder text) {
            Font base = new Font(Font.MONOSPACED, Font.BOLD, fontSize);
            Font font = zoom == 1 ? base : base.deriveFont(fontSize * zoom);
            Graphics2D probe = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB).createGraphics();
            FontMetrics fm = probe.getFontMetrics(font), bm = probe.getFontMetrics(base);
            int cw = Math.max(1, fm.charWidth('M'));
            int ch = Math.max(1, fm.getAscent() + fm.getDescent());
            float aspect = (float) Math.max(1, bm.charWidth('M')) / Math.max(1, bm.getAscent() + bm.getDescent());
            probe.dispose();

            int rows = Math.max(1, Math.round((float) img.getHeight() / img.getWidth() * cols * aspect));
            BufferedImage small = downscale(img, cols, rows);
            int width = cols * cw, height = rows * ch;
            width += width % 2;
            height += height % 2;

            BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = out.createGraphics();
            boolean paper = mode == 3;
            g.setColor(paper ? new Color(0xF4F1EA) : Color.BLACK);
            g.fillRect(0, 0, width, height);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setFont(font);
            int ascent = g.getFontMetrics().getAscent();

            String r = ramp != null && ramp.length() > 1 ? ramp : " @";
            int n = r.length() - 1;
            float k = (100 + contrast) / 100f, b = bright / 100f;
            float[] ls = new float[cols * rows];
            int[] ps = new int[cols * rows];

            for (int y = 0; y < rows; y++) {
                for (int x = 0; x < cols; x++) {
                    int p = small.getRGB(x, y);
                    int red = (p >> 16) & 255, green = (p >> 8) & 255, blue = p & 255;
                    float l = (0.299f * red + 0.587f * green + 0.114f * blue) / 255f;
                    l = Math.min(1, Math.max(0, (l - 0.5f) * k + 0.5f + b));
                    if (invert) l = 1 - l;
                    ls[y * cols + x] = l;
                    ps[y * cols + x] = p;
                }
            }
            boolean flip = fixedFlip != null ? fixedFlip : autoBg && median(ls, paper) > 0.5f;
            for (int y = 0; y < rows; y++) {
                for (int x = 0; x < cols; x++) {
                    float l = flip ? 1 - ls[y * cols + x] : ls[y * cols + x];
                    int p = ps[y * cols + x];
                    int red = (p >> 16) & 255, green = (p >> 8) & 255, blue = p & 255;
                    char c = r.charAt(Math.round((paper ? 1 - l : l) * n));
                    if (text != null) text.append(c);
                    if (c == ' ') continue;
                    if (mode == 1) {
                        float m = 0.55f + 0.75f * l;
                        g.setColor(new Color(Math.min(255, (int) (red * m)), Math.min(255, (int) (green * m)), Math.min(255, (int) (blue * m))));
                    } else if (mode == 0) {
                        g.setColor(new Color((int) (30 * l), (int) (70 + 185 * l), (int) (40 + 80 * l)));
                    } else if (mode == 2) {
                        int v = (int) (90 + 165 * l);
                        g.setColor(new Color(v, v, v));
                    } else {
                        g.setColor(new Color(0x16120C));
                    }
                    g.drawString(String.valueOf(c), x * cw, y * ch + ascent);
                }
                if (text != null) text.append('\n');
            }
            g.dispose();
            return out;
        }
    }

    static BufferedImage downscale(BufferedImage img, int tw, int th) {
        BufferedImage cur = img;
        int w = img.getWidth(), h = img.getHeight();
        while (w / 2 >= tw && h / 2 >= th) {
            w /= 2;
            h /= 2;
            cur = scale(cur, w, h);
        }
        return scale(cur, tw, th);
    }

    static BufferedImage scale(BufferedImage src, int w, int h) {
        BufferedImage o = new BufferedImage(Math.max(1, w), Math.max(1, h), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = o.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(src, 0, 0, o.getWidth(), o.getHeight(), null);
        g.dispose();
        return o;
    }

    static String ffmpeg() {
        for (String p : new String[]{"/opt/homebrew/bin/ffmpeg", "/usr/local/bin/ffmpeg", "/usr/bin/ffmpeg"}) {
            if (new File(p).canExecute()) return p;
        }
        return null;
    }

    static void run(String... cmd) throws Exception {
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        if (p.waitFor() != 0) throw new RuntimeException("команда завершилась с ошибкой: " + cmd[0]);
    }

    static BufferedImage readImage(File f) throws Exception {
        BufferedImage img = ImageIO.read(f);
        if (img != null) return img;
        File tmp = File.createTempFile("ascii", ".png");
        tmp.deleteOnExit();
        if (new File("/usr/bin/sips").canExecute()) {
            run("/usr/bin/sips", "-s", "format", "png", f.getAbsolutePath(), "--out", tmp.getAbsolutePath());
            img = ImageIO.read(tmp);
        }
        if (img == null) throw new RuntimeException("не получилось открыть картинку");
        return img;
    }

    static String ext(File f) {
        String n = f.getName();
        int d = n.lastIndexOf('.');
        return d > 0 ? n.substring(d + 1).toLowerCase() : "";
    }

    static String base(File f) {
        String n = f.getName();
        int d = n.lastIndexOf('.');
        return d > 0 ? n.substring(0, d) : n;
    }

    interface Progress {
        void step(int done, int total, String what);
    }

    static boolean convertVideo(File in, File out, Settings s, Progress pr) throws Exception {
        String ff = ffmpeg();
        if (ff == null) throw new RuntimeException("нет ffmpeg, поставь его командой: brew install ffmpeg");
        Path tmp = Files.createTempDirectory("ascii");
        Path frames = Files.createDirectory(tmp.resolve("in"));
        Path done = Files.createDirectory(tmp.resolve("out"));
        try {
            pr.step(0, 1, "Режу видео на кадры");
            run(ff, "-y", "-i", in.getAbsolutePath(), "-vf", "fps=24,scale='min(1280,iw)':-2", frames.resolve("f_%05d.png").toString());
            File[] list = frames.toFile().listFiles();
            if (list == null || list.length == 0) throw new RuntimeException("в видео не нашлось кадров");
            Arrays.sort(list);
            Settings v = s.copy();
            v.fixedFlip = false;
            if (v.autoBg) {
                int light = 0;
                for (int i = 0; i < list.length; i++) {
                    if (v.median(ImageIO.read(list[i])) > 0.5f) light++;
                    pr.step(i + 1, list.length, "Смотрю кадры");
                }
                v.fixedFlip = light * 2 > list.length;
            }
            for (int i = 0; i < list.length; i++) {
                BufferedImage img = ImageIO.read(list[i]);
                ImageIO.write(v.render(img, null), "png", done.resolve(list[i].getName()).toFile());
                pr.step(i + 1, list.length, "Рисую кадры");
            }
            pr.step(list.length, list.length, "Собираю видео со звуком");
            Path pcm = tmp.resolve("audio.pcm");
            int rate = audio(ff, in, pcm);
            List<String> cmd = new ArrayList<>(List.of(ff, "-y", "-framerate", "24", "-i", done.resolve("f_%05d.png").toString()));
            if (rate > 0) cmd.addAll(List.of("-f", "s16le", "-ar", String.valueOf(rate), "-ac", "2", "-i", pcm.toString(),
                    "-af", "apad", "-c:a", "aac", "-b:a", "160k", "-ar", "48000", "-shortest"));
            List<String> tail = List.of("-pix_fmt", "yuv420p", "-movflags", "+faststart", out.getAbsolutePath());
            List<String> hevc = new ArrayList<>(cmd);
            hevc.addAll(List.of("-c:v", "hevc_videotoolbox", "-q:v", "35", "-tag:v", "hvc1"));
            hevc.addAll(tail);
            try {
                run(hevc.toArray(new String[0]));
            } catch (Exception e) {
                cmd.addAll(List.of("-c:v", "libx264", "-preset", "faster", "-tune", "animation", "-crf", "23"));
                cmd.addAll(tail);
                run(cmd.toArray(new String[0]));
            }
            return v.fixedFlip;
        } finally {
            try (var walk = Files.walk(tmp)) {
                walk.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
            }
        }
    }

    static int audio(String ff, File in, Path pcm) {
        try { run(ff, "-y", "-i", in.getAbsolutePath(), "-map", "0:a:0", "-ac", "2", "-ar", "48000", "-f", "s16le", pcm.toString()); }
        catch (Exception e) { return 0; }
        double got = pcm.toFile().length() / 4.0 / 48000;
        if (got <= 0) return 0;
        try {
            Process p = new ProcessBuilder(new File(new File(ff).getParentFile(), "ffprobe").getPath(), "-v", "error",
                    "-select_streams", "a:0", "-show_entries", "stream=duration", "-of", "csv=p=0", in.getAbsolutePath()).start();
            double want = Double.parseDouble(new String(p.getInputStream().readAllBytes()).trim());
            p.waitFor();
            if (want > 0 && Math.abs(got / want - 1) > 0.1) return (int) Math.round(48000 * got / want);
        } catch (Exception ignored) {}
        return 48000;
    }

    Settings st = new Settings();
    BufferedImage source;
    File sourceFile;
    boolean isVideo;
    BufferedImage result;
    String text = "";
    boolean busy, dirty;

    JFrame frame;
    JComponent preview;
    JTextArea status = new JTextArea(" ", 3, 20);
    JButton videoBtn = new JButton("Сохранить видео");
    JProgressBar progress = new JProgressBar();
    JTextField custom = new JTextField(" .oO@");
    javax.swing.Timer debounce;

    public static void main(String[] args) throws Exception {
        if (args.length > 0) {
            System.setProperty("java.awt.headless", "true");
            File in = new File(args[0]);
            Settings s = new Settings();
            if (args.length > 1) s.cols = Math.max(30, Math.min(320, Integer.parseInt(args[1])));
            if (args.length > 2) s.mode = Math.max(0, List.of("matrix", "color", "white", "paper").indexOf(args[2]));
            File dir = in.getAbsoluteFile().getParentFile();
            if (VIDEO.contains(ext(in))) {
                convertVideo(in, new File(dir, base(in) + "_ascii.mp4"), s, (d, t, w) -> System.out.print("\r" + w + " " + d + "/" + t));
                System.out.println();
            } else {
                StringBuilder sb = new StringBuilder();
                ImageIO.write(s.render(readImage(in), sb), "png", new File(dir, base(in) + "_ascii.png"));
                Files.writeString(new File(dir, base(in) + "_ascii.txt").toPath(), sb);
            }
            System.out.println("Готово");
            return;
        }
        System.setProperty("apple.awt.application.name", "ASCII Studio");
        try { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()); } catch (Exception ignored) {}
        SwingUtilities.invokeLater(() -> new AsciiStudio().build());
    }

    void build() {
        frame = new JFrame("ASCII Studio");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        preview = new JComponent() {
            protected void paintComponent(Graphics g0) {
                Graphics2D g = (Graphics2D) g0;
                g.setColor(Color.BLACK);
                g.fillRect(0, 0, getWidth(), getHeight());
                if (result == null) {
                    g.setColor(new Color(0x7CF5A8));
                    g.setFont(new Font(Font.MONOSPACED, Font.BOLD, 18));
                    String s = "Перетащи сюда фото или видео";
                    g.drawString(s, (getWidth() - g.getFontMetrics().stringWidth(s)) / 2, getHeight() / 2);
                    return;
                }
                double k = Math.min((double) getWidth() / result.getWidth(), (double) getHeight() / result.getHeight());
                int w = (int) (result.getWidth() * k), h = (int) (result.getHeight() * k);
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.drawImage(result, (getWidth() - w) / 2, (getHeight() - h) / 2, w, h, null);
            }
        };
        preview.setPreferredSize(new Dimension(900, 620));
        preview.addComponentListener(new java.awt.event.ComponentAdapter() {
            public void componentResized(java.awt.event.ComponentEvent e) { refresh(); }
        });
        preview.setTransferHandler(new TransferHandler() {
            public boolean canImport(TransferSupport s) {
                return s.isDataFlavorSupported(DataFlavor.javaFileListFlavor);
            }

            @SuppressWarnings("unchecked")
            public boolean importData(TransferSupport s) {
                try {
                    List<File> files = (List<File>) s.getTransferable().getTransferData(DataFlavor.javaFileListFlavor);
                    if (!files.isEmpty()) open(files.get(0));
                    return true;
                } catch (Exception e) {
                    return false;
                }
            }
        });

        JPanel side = new JPanel();
        side.setLayout(new BoxLayout(side, BoxLayout.Y_AXIS));
        side.setBorder(BorderFactory.createEmptyBorder(14, 14, 14, 14));
        side.setPreferredSize(new Dimension(300, 620));

        JButton openBtn = new JButton("Открыть фото или видео…");
        openBtn.addActionListener(e -> chooseFile());
        add(side, openBtn);
        side.add(Box.createVerticalStrut(14));

        add(side, slider("Ширина в символах", 30, 320, st.cols, v -> st.cols = v, ""));

        JComboBox<String> rampBox = new JComboBox<>();
        for (String[] r : RAMPS) rampBox.addItem(r[0]);
        custom.setVisible(false);
        rampBox.addActionListener(e -> {
            String[] r = RAMPS[rampBox.getSelectedIndex()];
            custom.setVisible(r[1] == null);
            st.ramp = r[1] == null ? custom.getText() : r[1];
            side.revalidate();
            refresh();
        });
        custom.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            void upd() { if (RAMPS[rampBox.getSelectedIndex()][1] == null) { st.ramp = custom.getText(); refresh(); } }
            public void insertUpdate(javax.swing.event.DocumentEvent e) { upd(); }
            public void removeUpdate(javax.swing.event.DocumentEvent e) { upd(); }
            public void changedUpdate(javax.swing.event.DocumentEvent e) { upd(); }
        });
        add(side, new JLabel("Набор символов"));
        add(side, rampBox);
        add(side, custom);
        side.add(Box.createVerticalStrut(10));

        add(side, new JLabel("Цвет"));
        JPanel modes = new JPanel(new GridLayout(2, 2, 4, 4));
        ButtonGroup grp = new ButtonGroup();
        for (int i = 0; i < MODES.length; i++) {
            int m = i;
            JToggleButton b = new JToggleButton(MODES[i], i == st.mode);
            b.addActionListener(e -> { st.mode = m; refresh(); });
            grp.add(b);
            modes.add(b);
        }
        add(side, modes);
        side.add(Box.createVerticalStrut(10));

        add(side, slider("Яркость", -60, 60, st.bright, v -> st.bright = v, ""));
        add(side, slider("Контраст", -60, 100, st.contrast, v -> st.contrast = v, ""));
        add(side, slider("Размер символа", 6, 20, st.fontSize, v -> st.fontSize = v, " px"));

        JCheckBox inv = new JCheckBox("Инвертировать");
        inv.addActionListener(e -> { st.invert = inv.isSelected(); refresh(); });
        add(side, inv);
        JCheckBox autoBg = new JCheckBox("Пустой фон (авто-инверсия)", st.autoBg);
        autoBg.addActionListener(e -> { st.autoBg = autoBg.isSelected(); refresh(); });
        add(side, autoBg);
        side.add(Box.createVerticalStrut(12));

        JButton png = new JButton("Сохранить PNG");
        png.addActionListener(e -> savePng());
        JButton txt = new JButton("Сохранить TXT");
        txt.addActionListener(e -> saveTxt());
        JButton copy = new JButton("Копировать текст");
        copy.addActionListener(e -> {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
            status.setText("Текст скопирован");
        });
        videoBtn.setEnabled(false);
        videoBtn.addActionListener(e -> saveVideo());
        for (JButton b : new JButton[]{png, txt, copy, videoBtn}) {
            add(side, b);
            side.add(Box.createVerticalStrut(6));
        }
        status.setEditable(false);
        status.setLineWrap(true);
        status.setWrapStyleWord(true);
        status.setOpaque(false);
        status.setFont(UIManager.getFont("Label.font"));
        progress.setVisible(false);
        progress.setStringPainted(true);
        add(side, progress);
        add(side, status);
        side.add(Box.createVerticalGlue());

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, preview, new JScrollPane(side));
        split.setResizeWeight(1);
        frame.setContentPane(split);
        frame.pack();
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);

        debounce = new javax.swing.Timer(90, e -> rerender());
        debounce.setRepeats(false);
    }

    static void add(JPanel p, JComponent c) {
        c.setAlignmentX(Component.LEFT_ALIGNMENT);
        c.setMaximumSize(new Dimension(Integer.MAX_VALUE, c.getPreferredSize().height));
        p.add(c);
    }

    JPanel slider(String name, int min, int max, int val, IntConsumer set, String unit) {
        JPanel p = new JPanel(new BorderLayout());
        JLabel l = new JLabel(name);
        JLabel v = new JLabel(val + unit);
        JSlider s = new JSlider(min, max, val);
        s.addChangeListener(e -> {
            v.setText(s.getValue() + unit);
            set.accept(s.getValue());
            refresh();
        });
        p.add(l, BorderLayout.WEST);
        p.add(v, BorderLayout.EAST);
        p.add(s, BorderLayout.SOUTH);
        p.setBorder(BorderFactory.createEmptyBorder(4, 0, 4, 0));
        return p;
    }

    void refresh() {
        if (debounce != null) debounce.restart();
    }

    void rerender() {
        if (source == null) return;
        if (busy) { dirty = true; return; }
        busy = true;
        Settings s = st.copy();
        BufferedImage src = source;
        s.zoom = fit(src);
        new SwingWorker<BufferedImage, Void>() {
            StringBuilder sb = new StringBuilder();
            protected BufferedImage doInBackground() { return s.render(src, sb); }
            protected void done() {
                try { result = get(); text = sb.toString(); } catch (Exception ex) { status.setText("Ошибка: " + ex.getMessage()); }
                busy = false;
                preview.repaint();
                if (dirty) { dirty = false; rerender(); }
            }
        }.execute();
    }

    float fit(BufferedImage src) {
        if (preview.getWidth() <= 0 || preview.getHeight() <= 0) return 1;
        GraphicsConfiguration gc = preview.getGraphicsConfiguration();
        double sx = gc == null ? 1 : gc.getDefaultTransform().getScaleX();
        FontMetrics bm = preview.getFontMetrics(new Font(Font.MONOSPACED, Font.BOLD, st.fontSize));
        double w = st.cols * Math.max(1, bm.charWidth('M')), h = w * src.getHeight() / src.getWidth();
        double z = Math.min(preview.getWidth() * sx / w, preview.getHeight() * sx / h);
        return (float) Math.max(0.5, Math.min(4, z));
    }

    void chooseFile() {
        FileDialog fd = new FileDialog(frame, "Открыть фото или видео", FileDialog.LOAD);
        fd.setVisible(true);
        if (fd.getFile() != null) open(new File(fd.getDirectory(), fd.getFile()));
    }

    void open(File f) {
        status.setText("Открываю " + f.getName() + "…");
        new SwingWorker<BufferedImage, Void>() {
            boolean vid = VIDEO.contains(ext(f));
            protected BufferedImage doInBackground() throws Exception {
                if (!vid) return readImage(f);
                String ff = ffmpeg();
                if (ff == null) throw new RuntimeException("для видео нужен ffmpeg: brew install ffmpeg");
                File tmp = File.createTempFile("ascii", ".png");
                tmp.deleteOnExit();
                BufferedImage img = null;
                try { AsciiStudio.run(ff, "-y", "-ss", "1", "-i", f.getAbsolutePath(), "-frames:v", "1", "-vf", "scale='min(1280,iw)':-2", tmp.getAbsolutePath()); img = ImageIO.read(tmp); }
                catch (Exception ignored) {}
                if (img == null) { AsciiStudio.run(ff, "-y", "-i", f.getAbsolutePath(), "-frames:v", "1", "-vf", "scale='min(1280,iw)':-2", tmp.getAbsolutePath()); img = ImageIO.read(tmp); }
                if (img == null) throw new RuntimeException("не получилось достать кадр из видео");
                return img;
            }
            protected void done() {
                try {
                    source = get();
                    sourceFile = f;
                    isVideo = vid;
                    videoBtn.setEnabled(vid);
                    frame.setTitle("ASCII Studio — " + f.getName());
                    status.setText(vid ? "Видео: настрой вид по этому кадру и жми «Сохранить видео»" : "Фото: " + f.getName());
                    rerender();
                } catch (Exception ex) {
                    String m = ex.getCause() != null ? ex.getCause().getMessage() : ex.getMessage();
                    status.setText("Не открылось: " + m);
                    JOptionPane.showMessageDialog(frame, "Не открылось: " + m);
                }
            }
        }.execute();
    }

    File askSave(String suffix) {
        if (sourceFile == null) { status.setText("Сначала открой фото или видео"); return null; }
        FileDialog fd = new FileDialog(frame, "Сохранить", FileDialog.SAVE);
        fd.setDirectory(sourceFile.getAbsoluteFile().getParent());
        fd.setFile(base(sourceFile) + suffix);
        fd.setVisible(true);
        return fd.getFile() == null ? null : new File(fd.getDirectory(), fd.getFile());
    }

    void savePng() {
        if (result == null) return;
        File out = askSave("_ascii.png");
        if (out == null) return;
        try { ImageIO.write(st.copy().render(source, null), "png", out); status.setText("Сохранено: " + out.getName()); reveal(out); }
        catch (Exception e) { status.setText("Не сохранилось: " + e.getMessage()); }
    }

    void saveTxt() {
        File out = askSave("_ascii.txt");
        if (out == null) return;
        try { Files.writeString(out.toPath(), text); status.setText("Сохранено: " + out.getName()); reveal(out); }
        catch (Exception e) { status.setText("Не сохранилось: " + e.getMessage()); }
    }

    void saveVideo() {
        File out = askSave("_ascii.mp4");
        if (out == null) return;
        Settings s = st.copy();
        File in = sourceFile;
        videoBtn.setEnabled(false);
        progress.setVisible(true);
        progress.setValue(0);
        new SwingWorker<Boolean, Object[]>() {
            protected Boolean doInBackground() throws Exception {
                return convertVideo(in, out, s, (d, t, w) -> publish(new Object[]{d, t, w}));
            }
            protected void process(List<Object[]> chunks) {
                Object[] c = chunks.get(chunks.size() - 1);
                int d = (int) c[0], t = (int) c[1];
                progress.setMaximum(Math.max(1, t));
                progress.setValue(d);
                progress.setString(c[2] + (t > 1 ? " " + d + "/" + t : ""));
            }
            protected void done() {
                progress.setVisible(false);
                videoBtn.setEnabled(isVideo);
                try {
                    boolean flipped = get();
                    status.setText("Видео готово: " + out.getName() + (flipped ? ". Ролик в основном светлый — инверсия включена на весь ролик" : ""));
                    reveal(out);
                }
                catch (Exception ex) {
                    String m = ex.getCause() != null ? ex.getCause().getMessage() : ex.getMessage();
                    status.setText("Ошибка: " + m);
                    JOptionPane.showMessageDialog(frame, "Видео не получилось: " + m);
                }
            }
        }.execute();
    }

    static void reveal(File f) {
        try { new ProcessBuilder("open", "-R", f.getAbsolutePath()).start(); } catch (Exception ignored) {}
    }
}
