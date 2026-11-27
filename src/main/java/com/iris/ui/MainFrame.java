package com.iris.ui;

import com.iris.model.*;
import com.iris.real.*;

import java.io.File;
import javax.swing.*;
import javax.swing.border.*;
import javax.swing.tree.*;
import java.awt.*;
import java.nio.file.*;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import com.iris.export.PdfReportExporter;

public final class MainFrame extends JFrame {
    private static final Color NAVY = new Color(20, 45, 70), TURQ = new Color(22, 184, 177), BG = new Color(244, 246, 248), TEXT = new Color(37, 55, 70);
    private Path hpdhFile, mark1File, lastDirectory;
    private List<Path> issuerFiles = new ArrayList<>();
    private Worker worker;
    private RealDataset data = new RealDataset(List.of(), Map.of(), List.of(), "Sin datos procesados");
    private final AtomicBoolean cancelled = new AtomicBoolean();
    private final JLabel channelState = new JLabel("Canal: Sin archivo"), issuerState = new JLabel("Emisor: Sin archivo"), mark1State = new JLabel("Mark1: Sin archivo"), status = new JLabel("Sin datos procesados"), operationBanner = new JLabel("Selecciona un caso");
    private final JProgressBar progress = new JProgressBar();
    private final JTextArea search = new JTextArea(4, 10), inspector = new JTextArea(), mark1Log = new JTextArea(), evH = new JTextArea(), evV = new JTextArea(), evBH = new JTextArea(), evBV = new JTextArea();
    private final JTextField evidenceSearch = new JTextField(20);
    private final DefaultListModel<AppOperation> candidatesM = new DefaultListModel<>(), casesM = new DefaultListModel<>();
    private final JList<AppOperation> candidates = new JList<>(candidatesM), cases = new JList<>(casesM);
    private final Set<String> selectedIds = new LinkedHashSet<>();
    private final JPanel history = new JPanel(), request = new JPanel(new GridLayout(1, 2, 8, 0)), response = new JPanel(new GridLayout(1, 2, 8, 0));
    private final JTabbedPane tabs = new JTabbedPane(), evTabs = new JTabbedPane();
    private final DefaultListModel<String> seqM = new DefaultListModel<>();

    public MainFrame() {
        super("ÍRIS · Transaction Message Analyzer");
        candidates.setCellRenderer(
                operationRenderer()
        );

        cases.setCellRenderer(
                operationRenderer()
        );
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(1050, 700));
        setSize(1450, 900);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout());
        getContentPane().setBackground(BG);
        add(header(), BorderLayout.NORTH);
        add(body(), BorderLayout.CENTER);
    }

    private JComponent header() {
        JPanel p = new JPanel(new BorderLayout(18, 0));
        p.setBackground(NAVY);
        p.setBorder(new CompoundBorder(new MatteBorder(0, 0, 3, 0, TURQ), new EmptyBorder(12, 16, 12, 16)));
        JPanel brand = new JPanel(new BorderLayout(12, 0));
        brand.setOpaque(false);
        JLabel mark = new JLabel("◉");
        mark.setForeground(TURQ);
        mark.setFont(mark.getFont().deriveFont(Font.BOLD, 30f));
        JPanel words = new JPanel();
        words.setOpaque(false);
        words.setLayout(new BoxLayout(words, BoxLayout.Y_AXIS));
        JLabel title = new JLabel("Í R I S");
        title.setForeground(Color.WHITE);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 24f));
        JLabel sub = new JLabel("Transaction Message Analyzer");
        sub.setForeground(new Color(205, 220, 232));
        words.add(title);
        words.add(sub);
        brand.add(mark, BorderLayout.WEST);
        brand.add(words);
        p.add(brand, BorderLayout.WEST);
        JPanel a = new JPanel(new GridBagLayout());
        a.setOpaque(false);
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(2, 4, 2, 4);
        g.gridy = 0;
        g.gridx = 0;
        a.add(button("Archivo Channel", e -> choose(true)), g);
        g.gridx = 1;
        a.add(button("Archivo Issuer", e -> choose(false)), g);
        g.gridx = 2;
        a.add(button("Archivo Mark1", e -> chooseMark1()), g);
        g.gridx = 3;
        a.add(button("Procesar", e -> process()), g);
        g.gridx = 4;
        progress.setPreferredSize(new Dimension(60, 18));
        a.add(progress, g);
        g.gridx = 5;
        a.add(button("Cancelar", e -> cancel()), g);
        g.gridx = 6;
        a.add(
                button(
                        "PDF detallado",
                        e -> exportPdf()
                ),
                g
        );
        g.gridy = 1;
        g.gridx = 0;
        g.gridwidth = 1;
        channelState.setForeground(new Color(205, 220, 232));
        issuerState.setForeground(new Color(205, 220, 232));
        mark1State.setForeground(new Color(205, 220, 232));
        a.add(channelState, g);
        g.gridx = 1;
        a.add(issuerState, g);
        g.gridx = 2;
        a.add(mark1State, g);
        p.add(a, BorderLayout.EAST);
        return p;
    }

    private JButton button(String s, java.awt.event.ActionListener l) {
        JButton b = new JButton(s);
        b.addActionListener(l);
        return b;
    }

    private JComponent body() {
        JSplitPane sp = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left(), center());
        sp.setResizeWeight(.2);
        sp.setDividerLocation(285);
        sp.setBorder(null);
        return sp;
    }

    private JComponent left() {
        JPanel p = panel(new BorderLayout(0, 8));
        p.setBorder(new CompoundBorder(new MatteBorder(0, 0, 0, 1, new Color(220, 226, 232)), new EmptyBorder(12, 12, 12, 12)));
        JLabel x = new JLabel("Mis casos");
        x.setFont(x.getFont().deriveFont(Font.BOLD, 18f));
        p.add(x, BorderLayout.NORTH);
        JPanel q = panel(new BorderLayout(0, 5));
        q.add(new JLabel("Buscar DE11 (uno por línea)"), BorderLayout.NORTH);
        q.add(new JScrollPane(search));
        q.add(button("Buscar", e -> search()), BorderLayout.SOUTH);
        JPanel found = panel(new BorderLayout());
        found.setBorder(new TitledBorder("Coincidencias"));
        candidates.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        found.add(new JScrollPane(candidates));
        found.add(button("Agregar elegidos", e -> addCases()), BorderLayout.SOUTH);
        JSplitPane top = new JSplitPane(JSplitPane.VERTICAL_SPLIT, q, found);
        top.setResizeWeight(.45);
        top.setBorder(null);
        JPanel chosen = panel(new BorderLayout());
        chosen.setBorder(new TitledBorder("Casos seleccionados"));
        chosen.add(new JScrollPane(cases));
        chosen.add(button("Quitar caso", e -> removeCase()), BorderLayout.SOUTH);
        JSplitPane all = new JSplitPane(JSplitPane.VERTICAL_SPLIT, top, chosen);
        all.setResizeWeight(.48);
        all.setBorder(null);
        p.add(all);
        cases.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) showOp(cases.getSelectedValue());
        });
        return p;
    }

    private JComponent center() {
        JPanel root = new JPanel(new BorderLayout(0, 8));
        root.setBackground(BG);
        root.setBorder(new EmptyBorder(10, 10, 10, 10));
        operationBanner.setOpaque(true);
        operationBanner.setBackground(new Color(232, 247, 246));
        operationBanner.setForeground(TEXT);
        operationBanner.setFont(operationBanner.getFont().deriveFont(Font.BOLD, 15f));
        operationBanner.setBorder(new CompoundBorder(new MatteBorder(0, 4, 0, 0, TURQ), new EmptyBorder(8, 10, 8, 10)));
        history.setLayout(new BoxLayout(history, BoxLayout.X_AXIS));
        history.setBackground(Color.WHITE);
        JScrollPane hs = new JScrollPane(history, JScrollPane.VERTICAL_SCROLLBAR_NEVER, JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        hs.setBorder(new TitledBorder("Historial de operaciones relacionadas"));
        hs.setPreferredSize(new Dimension(100, 88));
        JPanel top = panel(new BorderLayout(0, 6));
        top.add(operationBanner, BorderLayout.NORTH);
        top.add(hs, BorderLayout.CENTER);
        root.add(top, BorderLayout.NORTH);
        tabs.addTab("Solicitud", request);
        tabs.addTab("Respuesta", response);
        tabs.addTab("Secuencia", new JScrollPane(new JList<>(seqM)));
        tabs.addTab("Evidencia", evidence());
        JPanel compare = panel(new BorderLayout());
        compare.setBorder(new TitledBorder("Comparación Channel / Issuer"));
        compare.add(tabs);
        inspector.setEditable(false);
        inspector.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        JScrollPane ins = new JScrollPane(inspector);
        ins.setBorder(new TitledBorder("Inspector del elemento seleccionado"));
        JSplitPane vertical = new JSplitPane(JSplitPane.VERTICAL_SPLIT, compare, ins);
        vertical.setResizeWeight(.68);
        vertical.setDividerLocation(520);
        root.add(vertical);
        status.setForeground(TEXT);
        status.setBorder(new EmptyBorder(5, 8, 5, 8));
        root.add(status, BorderLayout.SOUTH);
        return root;
    }

    private JComponent evidence() {
        JPanel p = panel(new BorderLayout(0, 6));
        JPanel tools = panel(new FlowLayout(FlowLayout.LEFT, 6, 3));
        tools.add(new JLabel("Buscar en evidencia:"));
        tools.add(evidenceSearch);
        tools.add(button("Anterior", e -> findEv(false)));
        tools.add(button("Siguiente", e -> findEv(true)));
        tools.add(button("Copiar fragmento", e -> {
            JTextArea a = currentEv();
            a.selectAll();
            a.copy();
            a.select(0, 0);
        }));
        p.add(tools, BorderLayout.NORTH);
        for (JTextArea a : List.of(evH, mark1Log, evV, evBH, evBV)) {
            a.setEditable(false);
            a.setFont(new Font(Font.MONOSPACED, 0, 12));
        }
        evTabs.addTab("Channel", new JScrollPane(evH));
        evTabs.addTab("Mark1", new JScrollPane(mark1Log));
        evTabs.addTab("Issuer", new JScrollPane(evV));
        JSplitPane both = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, new JScrollPane(evBH), new JScrollPane(evBV));
        both.setResizeWeight(.5);
        evTabs.addTab("Ambos", both);
        p.add(evTabs);
        return p;
    }

    private JPanel panel(LayoutManager m) {
        JPanel p = new JPanel(m);
        p.setBackground(Color.WHITE);
        return p;
    }

    private void choose(boolean hpdh) {

        JFileChooser fc =
                lastDirectory == null
                        ? new JFileChooser()
                        : new JFileChooser(lastDirectory.toFile());

        fc.setDialogTitle(
                hpdh
                        ? "Seleccionar archivo de log Channel"
                        : "Seleccionar archivos de log Issuers"
        );

        fc.setFileSelectionMode(
                JFileChooser.FILES_ONLY
        );

        fc.setMultiSelectionEnabled(
                !hpdh
        );

        fc.setAcceptAllFileFilterUsed(true);

        fc.addChoosableFileFilter(
                new javax.swing.filechooser.FileNameExtensionFilter(
                        "Archivos de log",
                        "log"
                )
        );

        fc.addChoosableFileFilter(
                new javax.swing.filechooser.FileNameExtensionFilter(
                        "Archivos de texto",
                        "txt"
                )
        );

        if (
                fc.showOpenDialog(this)
                        != JFileChooser.APPROVE_OPTION
        ) {
            return;
        }

        if (hpdh) {

            Path selected =
                    fc.getSelectedFile().toPath();

            hpdhFile =
                    selected;

            lastDirectory =
                    selected.getParent();

            channelState.setText(
                    shortName(selected)
            );

            channelState.setToolTipText(
                    selected
                            .toAbsolutePath()
                            .toString()
            );

            return;
        }

        // Issuers permite seleccionar varios archivos.
        issuerFiles.clear();

        for (File selectedFile : fc.getSelectedFiles()) {

            Path selected =
                    selectedFile.toPath();

            issuerFiles.add(
                    selected
            );

            lastDirectory =
                    selected.getParent();
        }

        // Mostramos cuántos archivos de Issuers quedaron cargados.
        if (issuerFiles.isEmpty()) {

            issuerState.setText(
                    "Ningún archivo"
            );

            issuerState.setToolTipText(
                    null
            );

        } else if (issuerFiles.size() == 1) {

            Path selected =
                    issuerFiles.get(0);

            issuerState.setText(
                    shortName(selected)
            );

            issuerState.setToolTipText(
                    selected
                            .toAbsolutePath()
                            .toString()
            );

        } else {

            issuerState.setText(
                    issuerFiles.size()
                            + " archivos Issuers"
            );

            StringBuilder tooltip =
                    new StringBuilder();

            for (Path issuer : issuerFiles) {

                if (tooltip.length() > 0) {
                    tooltip.append(
                            System.lineSeparator()
                    );
                }

                tooltip.append(
                        issuer
                                .toAbsolutePath()
                );
            }

            issuerState.setToolTipText(
                    tooltip.toString()
            );
        }
    }

    private void chooseMark1() {
        JFileChooser fc =
                lastDirectory == null
                        ? new JFileChooser()
                        : new JFileChooser(lastDirectory.toFile());

        fc.setDialogTitle("Seleccionar archivo Mark1");
        fc.setFileSelectionMode(JFileChooser.FILES_ONLY);
        fc.setAcceptAllFileFilterUsed(true);
        fc.addChoosableFileFilter(
                new javax.swing.filechooser.FileNameExtensionFilter(
                        "Archivos de log",
                        "log"
                )
        );
        fc.addChoosableFileFilter(
                new javax.swing.filechooser.FileNameExtensionFilter(
                        "Archivos de texto",
                        "txt"
                )
        );

        if (fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }

        mark1File = fc.getSelectedFile().toPath();
        lastDirectory = mark1File.getParent();
        mark1State.setText(shortName(mark1File));
        mark1State.setToolTipText(mark1File.toAbsolutePath().toString());
    }

    private String shortName(Path p) {
        String s = p.getFileName().toString();
        return s.length() > 28 ? s.substring(0, 25) + "..." : s;
    }

    private ListCellRenderer<AppOperation> operationRenderer() {

        return new ListCellRenderer<AppOperation>() {

            private final DefaultListCellRenderer delegate =
                    new DefaultListCellRenderer();

            @Override
            public Component getListCellRendererComponent(
                    JList<? extends AppOperation> list,
                    AppOperation operation,
                    int index,
                    boolean isSelected,
                    boolean cellHasFocus
            ) {

                JLabel label =
                        (JLabel) delegate.getListCellRendererComponent(
                                list,
                                operation,
                                index,
                                isSelected,
                                cellHasFocus
                        );


                if (operation == null) {
                    return label;
                }


                /*
                 * Nombre corto:
                 *
                 * Compra
                 * Anulación
                 * Reverso
                 * Avance
                 * etc.
                 */
                String operationName =
                        OperationNameBuilder.shortName(
                                operation
                        );


                /*
                 * Saber si la operación es hija.
                 */
                OperationRelation parentRelation =
                        findParentRelation(
                                operation.id()
                        );
                if (
                        parentRelation != null
                                &&
                                parentRelation.type()
                                        == OperationRelation.Type.RETRANSMISSION
                ) {

                    operationName =
                            "Retransmisión · "
                                    + operationName;
                }

                if (
                        parentRelation != null
                                &&
                                parentRelation.type()
                                        == OperationRelation.Type.LAST_TRANSACTION_INQUIRY
                ) {

                    operationName =
                            "Consulta última transacción";
                }

                String prefix =
                        parentRelation == null
                                ? ""
                                : "└── ";


                /*
                 * correlationId abreviada.
                 */
                String shortCid =
                        operation.correlationId();


                if (
                        shortCid != null
                                &&
                                shortCid.length() > 8
                ) {

                    shortCid =
                            shortCid.substring(
                                    0,
                                    8
                            );
                }


                label.setText(
                        prefix
                                + operationName
                                + " · "
                                + operation.de11()
                                + " · "
                                + nv(shortCid)
                );


                /*
                 * Sangría adicional para hijos.
                 */
                label.setBorder(
                        new EmptyBorder(
                                3,
                                parentRelation == null
                                        ? 3
                                        : 12,
                                3,
                                3
                        )
                );


                return label;
            }
        };
    }

    private void process() {
        if (hpdhFile == null && issuerFiles.isEmpty()) {
            JOptionPane.showMessageDialog(
                    this,
                    "Selecciona un archivo Channel o Issuer para identificar los casos. Mark1 se asocia a esos casos mediante correlationId."
            );
            return;
        }
        cancelled.set(false);
        progress.setIndeterminate(true);
        status.setText("Procesando archivos locales...");
        worker = new Worker();
        worker.execute();
    }

    private void cancel() {
        cancelled.set(true);
        if (worker != null) worker.cancel(true);
    }

    private final class Worker extends SwingWorker<RealDataset, Void> {
        protected RealDataset doInBackground() throws Exception {
            return new RealProcessor().process(hpdhFile, issuerFiles, mark1File, cancelled);
        }

        protected void done() {
            progress.setIndeterminate(false);
            if (cancelled.get() || isCancelled()) {
                status.setText("Procesamiento cancelado. No se cargaron datos parciales.");
                return;
            }
            try {
                data = get();
                selectedIds.clear();
                casesM.clear();
                candidatesM.clear();
                status.setText(data.summary());
                JOptionPane.showMessageDialog(MainFrame.this, data.summary(), "Procesamiento finalizado", JOptionPane.INFORMATION_MESSAGE);
            } catch (Exception e) {
                Throwable c = e.getCause() == null ? e : e.getCause();
                status.setText("Error: " + c.getMessage());
                JOptionPane.showMessageDialog(MainFrame.this, c.toString(), "Error de procesamiento", JOptionPane.ERROR_MESSAGE);
            }
        }
    }

    private void search() {

        candidatesM.clear();

        List<String> missing =
                new ArrayList<>();

        /*
         * Evita que una misma operación aparezca duplicada
         * si fue encontrada directamente y además como hija.
         */
        Set<String> addedIds =
                new LinkedHashSet<>();


        for (
                String line :
                search.getText().split("\\R")
        ) {

            String query =
                    line.trim();


            if (query.isEmpty()) {
                continue;
            }


            /*
             * Operaciones encontradas directamente
             * por el P11 introducido.
             */
            List<AppOperation> matches =
                    data
                            .byDe11()
                            .getOrDefault(
                                    query,
                                    List.of()
                            );


            if (matches.isEmpty()) {

                missing.add(
                        query
                );

                continue;
            }


            for (
                    AppOperation match :
                    matches
            ) {

                /*
                 * =================================================
                 * ¿LA OPERACIÓN ENCONTRADA ES HIJA?
                 * =================================================
                 *
                 * Ejemplo:
                 *
                 * Buscar:
                 * 019567
                 *
                 * donde:
                 *
                 * 019566 = COMPRA ORIGINAL
                 * 019567 = ANULACIÓN
                 *
                 * Queremos mostrar:
                 *
                 * 019566 · COMPRA ORIGINAL
                 * └── 019567 · ANULACIÓN
                 */

                OperationRelation parentRelation =
                        findParentRelation(
                                match.id()
                        );


                if (parentRelation != null) {

                    AppOperation parent =
                            findOperation(
                                    parentRelation
                                            .originalOperationId()
                            );


                    /*
                     * Primero agregar la compra original.
                     */
                    if (
                            parent != null
                                    &&
                                    addedIds.add(
                                            parent.id()
                                    )
                    ) {

                        candidatesM.addElement(
                                parent
                        );
                    }


                    /*
                     * Después agregar todos los hijos de
                     * esa compra original.
                     */
                    if (parent != null) {

                        addRelatedCandidates(
                                parent,
                                addedIds
                        );

                    } else {

                        /*
                         * Si por cualquier razón no conseguimos
                         * recuperar el padre, no perdemos la
                         * operación buscada.
                         */
                        if (
                                addedIds.add(
                                        match.id()
                                )
                        ) {

                            candidatesM.addElement(
                                    match
                            );
                        }
                    }


                    continue;
                }


                /*
                 * =================================================
                 * OPERACIÓN RAÍZ
                 * =================================================
                 *
                 * Ejemplo:
                 *
                 * Buscar:
                 * 019566
                 *
                 * Resultado:
                 *
                 * 019566 · COMPRA ORIGINAL
                 * └── 019567 · ANULACIÓN
                 */

                if (
                        addedIds.add(
                                match.id()
                        )
                ) {

                    candidatesM.addElement(
                            match
                    );
                }


                /*
                 * Añadir sus operaciones relacionadas.
                 */
                addRelatedCandidates(
                        match,
                        addedIds
                );
            }
        }


        status.setText(

                missing.isEmpty()

                        ? "Coincidencias encontradas. "
                        + "Selecciona las operaciones a agregar."

                        : "DE11 no encontrados: "
                        + String.join(
                        ", ",
                        missing
                )
        );
    }

    private void addRelatedCandidates(
            AppOperation parent,
            Set<String> addedIds
    ) {

        for (
                OperationRelation relation :
                data.relations()
        ) {

            if (
                    !relation
                            .originalOperationId()
                            .equals(
                                    parent.id()
                            )
            ) {

                continue;
            }


            AppOperation child =
                    findOperation(
                            relation
                                    .relatedOperationId()
                    );


            if (
                    child != null
                            &&
                            addedIds.add(
                                    child.id()
                            )
            ) {

                candidatesM.addElement(
                        child
                );
            }
        }
    }


    private OperationRelation findParentRelation(
            String operationId
    ) {

        for (
                OperationRelation relation :
                data.relations()
        ) {

            if (
                    relation
                            .relatedOperationId()
                            .equals(
                                    operationId
                            )
            ) {

                return relation;
            }
        }


        return null;
    }


    private AppOperation findOperation(
            String operationId
    ) {

        for (
                AppOperation operation :
                data.operations()
        ) {

            if (
                    operation
                            .id()
                            .equals(
                                    operationId
                            )
            ) {

                return operation;
            }
        }


        return null;
    }

    private void addCases() {

        for (AppOperation selected : candidates.getSelectedValuesList()) {

            OperationRelation parentRelation =
                    findParentRelation(
                            selected.id()
                    );

            /*
             * Si seleccionamos un hijo:
             *
             * Compra
             * └── Anulación  <- seleccionada
             *
             * agregamos primero el padre y luego
             * todos los hijos del padre.
             */
            if (parentRelation != null) {

                AppOperation parent =
                        findOperation(
                                parentRelation.originalOperationId()
                        );

                if (parent != null) {

                    addCaseIfMissing(
                            parent
                    );

                    addRelatedCases(
                            parent
                    );

                } else {

                    addCaseIfMissing(
                            selected
                    );
                }

                continue;
            }

            /*
             * Si seleccionamos un padre:
             *
             * Compra <- seleccionada
             * └── Anulación
             *
             * agregamos el padre y todos sus hijos.
             *
             * Si es independiente, simplemente
             * no encontrará hijos.
             */
            addCaseIfMissing(
                    selected
            );

            addRelatedCases(
                    selected
            );
        }
    }


    private void addRelatedCases(
            AppOperation parent
    ) {

        for (OperationRelation relation : data.relations()) {

            if (
                    !relation.originalOperationId()
                            .equals(
                                    parent.id()
                            )
            ) {
                continue;
            }

            AppOperation child =
                    findOperation(
                            relation.relatedOperationId()
                    );

            if (child != null) {

                addCaseIfMissing(
                        child
                );
            }
        }
    }


    private void addCaseIfMissing(
            AppOperation operation
    ) {

        if (
                operation != null
                        &&
                        selectedIds.add(
                                operation.id()
                        )
        ) {

            casesM.addElement(
                    operation
            );
        }
    }


    private void removeCase() {

        AppOperation operation =
                cases.getSelectedValue();

        if (operation != null) {

            selectedIds.remove(
                    operation.id()
            );

            casesM.removeElement(
                    operation
            );

            clear();
        }
    }

    private void exportPdf() {

        /*
         * Tomar TODOS los casos que actualmente
         * están en "Casos seleccionados".
         */
        List<AppOperation> operations =
                new ArrayList<>();

        for (
                int i = 0;
                i < casesM.size();
                i++
        ) {

            operations.add(
                    casesM.getElementAt(i)
            );
        }


        if (operations.isEmpty()) {

            JOptionPane.showMessageDialog(
                    this,
                    "No hay casos seleccionados para exportar.",
                    "Exportar PDF",
                    JOptionPane.WARNING_MESSAGE
            );

            return;
        }


        /*
         * Selector de ubicación.
         */
        JFileChooser chooser =
                lastDirectory == null
                        ? new JFileChooser()
                        : new JFileChooser(
                        lastDirectory.toFile()
                );


        chooser.setDialogTitle("Guardar PDF detallado");


        chooser.setFileSelectionMode(
                JFileChooser.FILES_ONLY
        );


        chooser.setAcceptAllFileFilterUsed(
                false
        );


        chooser.setFileFilter(
                new javax.swing.filechooser.FileNameExtensionFilter(
                        "Documento PDF (*.pdf)",
                        "pdf"
                )
        );


        String suggestedName = "Casos_Detallados.pdf";


        chooser.setSelectedFile(
                new java.io.File(
                        suggestedName
                )
        );


        int result =
                chooser.showSaveDialog(
                        this
                );


        if (
                result != JFileChooser.APPROVE_OPTION
        ) {

            return;
        }


        Path output =
                chooser
                        .getSelectedFile()
                        .toPath();


        /*
         * Agregar .pdf automáticamente.
         */
        String fileName =
                output
                        .getFileName()
                        .toString();


        if (
                !fileName
                        .toLowerCase(
                                Locale.ROOT
                        )
                        .endsWith(
                                ".pdf"
                        )
        ) {

            output =
                    output.resolveSibling(
                            fileName + ".pdf"
                    );
        }


        /*
         * Recordar último directorio.
         */
        Path parent =
                output
                        .toAbsolutePath()
                        .getParent();


        if (parent != null) {

            lastDirectory =
                    parent;
        }


        /*
         * Preguntar antes de sobrescribir.
         */
        if (
                Files.exists(
                        output
                )
        ) {

            int overwrite =
                    JOptionPane.showConfirmDialog(
                            this,
                            "El archivo ya existe:\n\n"
                                    + output
                                    + "\n\n¿Deseas reemplazarlo?",
                            "Reemplazar PDF",
                            JOptionPane.YES_NO_OPTION,
                            JOptionPane.WARNING_MESSAGE
                    );


            if (
                    overwrite
                            != JOptionPane.YES_OPTION
            ) {

                return;
            }
        }


        /*
         * Generar.
         */
        try {

            status.setText(
                    "Generando PDF..."
            );


            PdfReportExporter.exportComplete(
                    output,
                    operations,
                    data.relations()
            );


            status.setText(
                    "PDF generado: "
                            + output.getFileName()
            );


            JOptionPane.showMessageDialog(
                    this,
                    "PDF generado correctamente.\n\n"
                            + output.toAbsolutePath(),
                    "Exportación finalizada",
                    JOptionPane.INFORMATION_MESSAGE
            );


        } catch (Exception ex) {

            status.setText(
                    "Error generando PDF: "
                            + ex.getMessage()
            );


            JOptionPane.showMessageDialog(
                    this,
                    "No fue posible generar el PDF.\n\n"
                            + ex,
                    "Error de exportación",
                    JOptionPane.ERROR_MESSAGE
            );
        }
    }

    private void showOp(AppOperation o) {
        clear();
        if (o == null) return;
        operationBanner.setText("  DE11 · " + o.de11() + "    |    correlationId: " + o.correlationId() + "    |    RRN: " + nv(o.rrn()));
        populateSequence(o);
        String displayedName =
                OperationNameBuilder.fullName(o);

        OperationRelation parentRelation =
                findParentRelation(
                        o.id()
                );

        if (
                parentRelation != null
                        &&
                        parentRelation.type()
                                == OperationRelation.Type.RETRANSMISSION
        ) {

            displayedName =
                    "Retransmisión · "
                            + displayedName;
        }

        history.add(
                new JLabel(
                        "  "
                                + displayedName
                                + "  "
                )
        );
        addView(
                request,
                pick(o, "HPDH", AppMessage.Direction.REQUEST),
                "Request Channel"
        );

        AppMessage issuerRequest =
                pick(
                        o,
                        "VISA",
                        AppMessage.Direction.REQUEST
                );

        String issuerRequestName =
                "Request Visa";

        if (issuerRequest == null) {

            issuerRequest =
                    pick(
                            o,
                            "MASTERCARD",
                            AppMessage.Direction.REQUEST
                    );

            issuerRequestName =
                    "Request Mastercard";
        }

        addView(
                request,
                issuerRequest,
                issuerRequestName
        );

        AppMessage issuerResponse =
                pick(
                        o,
                        "VISA",
                        AppMessage.Direction.RESPONSE
                );

        String issuerResponseName =
                "Response Visa";

        if (issuerResponse == null) {

            issuerResponse =
                    pick(
                            o,
                            "MASTERCARD",
                            AppMessage.Direction.RESPONSE
                    );

            issuerResponseName =
                    "Response Mastercard";
        }

        addView(
                response,
                issuerResponse,
                issuerResponseName
        );

        addView(
                response,
                pick(o, "HPDH", AppMessage.Direction.RESPONSE),
                "Response Channel"
        );
        evH.setText(o.evidenceHpdh());
        evV.setText(o.evidenceIssuer());
        evBH.setText(o.evidenceHpdh());
        evBV.setText(o.evidenceIssuer());
        mark1Log.setText(o.evidenceMark1());
        inspector.setText("DE11: " + o.de11() + "\nCorrelationId: " + o.correlationId() + "\nRRN: " + nv(o.rrn()) + "\nTerminal: " + nv(o.terminal()) + "\n\nDiagnóstico:\n" + String.join("\n", o.diagnostics()));
        history.revalidate();
        request.revalidate();
        response.revalidate();
    }

    private void populateSequence(AppOperation operation) {
        List<SequenceEvent> events = new ArrayList<>();

        TimeRange channel = messageTimes(operation, "HPDH");
        addEvent(events, "Channel · Request", channel.start());
        addEvent(events, "Channel · Response", channel.end());

        TimeRange mark1 = evidenceTimes(operation.evidenceMark1());
        addEvent(events, "Mark1 · Primer evento", mark1.start());
        addEvent(events, "Mark1 · Último evento", mark1.end());

        String issuer = operation.messages().stream()
                .map(AppMessage::protocol)
                .filter(protocol -> protocol.equals("VISA") || protocol.equals("MASTERCARD"))
                .findFirst()
                .orElse(null);
        TimeRange issuerTimes = issuer == null
                ? TimeRange.EMPTY
                : messageTimes(operation, issuer);
        String issuerLabel = issuer == null
                ? "Visa/Mastercard"
                : issuer.equals("VISA") ? "Visa" : "Mastercard";
        addEvent(events, issuerLabel + " · Request", issuerTimes.start());
        addEvent(events, issuerLabel + " · Response", issuerTimes.end());

        events.stream()
                .filter(event -> event.timestamp() != null)
                .sorted(Comparator.comparing(event -> event.timestamp().toInstant()))
                .forEach(event -> seqM.addElement(
                        event.label() + " · " + formatTimestamp(event.timestamp())
                ));

        events.stream()
                .filter(event -> event.timestamp() == null)
                .forEach(event -> seqM.addElement(event.label() + " · Hora no disponible"));

        seqM.addElement("");
        seqM.addElement("Duraciones");
        seqM.addElement("Total Channel (Request → Response) · " + formatDuration(channel));
        seqM.addElement("Mark1 (primer → último evento) · " + formatDuration(mark1));
        seqM.addElement(issuerLabel + " (Request → Response) · " + formatDuration(issuerTimes));
    }

    private TimeRange messageTimes(AppOperation operation, String protocol) {
        List<OffsetDateTime> requests = operation.messages().stream()
                .filter(message -> message.protocol().equalsIgnoreCase(protocol))
                .filter(message -> message.direction() == AppMessage.Direction.REQUEST)
                .map(AppMessage::timestamp)
                .filter(Objects::nonNull)
                .toList();
        List<OffsetDateTime> responses = operation.messages().stream()
                .filter(message -> message.protocol().equalsIgnoreCase(protocol))
                .filter(message -> message.direction() == AppMessage.Direction.RESPONSE)
                .map(AppMessage::timestamp)
                .filter(Objects::nonNull)
                .toList();

        return new TimeRange(earliest(requests), latest(responses));
    }

    private TimeRange evidenceTimes(String evidence) {
        if (evidence == null || evidence.isBlank()) {
            return TimeRange.EMPTY;
        }

        OffsetDateTime first = null;
        OffsetDateTime last = null;
        for (String line : evidence.split("\\R")) {
            OffsetDateTime timestamp = LogTimestamp.first(line);
            if (timestamp == null) {
                continue;
            }
            if (first == null || timestamp.toInstant().isBefore(first.toInstant())) {
                first = timestamp;
            }
            if (last == null || timestamp.toInstant().isAfter(last.toInstant())) {
                last = timestamp;
            }
        }
        return new TimeRange(first, last);
    }

    private OffsetDateTime earliest(List<OffsetDateTime> timestamps) {
        return timestamps.stream()
                .min(Comparator.comparing(OffsetDateTime::toInstant))
                .orElse(null);
    }

    private OffsetDateTime latest(List<OffsetDateTime> timestamps) {
        return timestamps.stream()
                .max(Comparator.comparing(OffsetDateTime::toInstant))
                .orElse(null);
    }

    private void addEvent(List<SequenceEvent> events, String label, OffsetDateTime timestamp) {
        events.add(new SequenceEvent(label, timestamp));
    }

    private String formatTimestamp(OffsetDateTime timestamp) {
        return timestamp.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS XXX"));
    }

    private String formatDuration(TimeRange range) {
        if (range.start() == null || range.end() == null) {
            return "No disponible (faltan marcas de tiempo)";
        }

        long millis = Duration.between(
                range.start().toInstant(),
                range.end().toInstant()
        ).toMillis();
        if (millis < 0) {
            return "No disponible (orden temporal inválido)";
        }
        return String.format(Locale.ROOT, "%d.%03d s", millis / 1000, millis % 1000);
    }

    private record TimeRange(OffsetDateTime start, OffsetDateTime end) {
        private static final TimeRange EMPTY = new TimeRange(null, null);
    }

    private record SequenceEvent(String label, OffsetDateTime timestamp) {
    }

    private AppMessage pick(AppOperation o, String p, AppMessage.Direction d) {
        return o.messages().stream().filter(x -> x.protocol().equals(p) && x.direction() == d).findFirst().orElse(null);
    }

    private String displayProtocol(String protocol) {
        return protocol.equals("HPDH") ? "Channel" : protocol;
    }

    private void addView(
            JPanel parent,
            AppMessage m,
            String title
    ) {

        JPanel box = panel(
                new BorderLayout()
        );

        box.setBorder(
                new TitledBorder(title)
        );

        /*
         * MENSAJE NO ENCONTRADO
         */
        if (m == null) {

            JLabel label = new JLabel(
                    title.startsWith("Response")
                            ? "Respuesta no encontrada en los datos cargados"
                            : "Mensaje no encontrado en los datos cargados",
                    SwingConstants.CENTER
            );

            label.setForeground(
                    new Color(
                            160,
                            70,
                            40
                    )
            );

            box.add(
                    label,
                    BorderLayout.CENTER
            );

        } else {

            /*
             * RAÍZ DEL ÁRBOL
             */
            DefaultMutableTreeNode root =
                    new DefaultMutableTreeNode(
                            displayProtocol(m.protocol())
                                    + " · "
                                    + m.direction()
                    );

            /*
             * CAMPOS / SUBCAMPOS / TAGS
             */
            for (FieldNode field : m.fields()) {

                root.add(
                        node(field)
                );
            }

            /*
             * CREAR ÁRBOL
             */
            JTree tree =
                    new JTree(root);

            tree.setRootVisible(true);
            tree.setShowsRootHandles(true);

            /*
             * ABRIR TODO AUTOMÁTICAMENTE.
             *
             * Aplica para:
             *
             * HPDH Request
             * HPDH Response
             * Visa Request
             * Visa Response
             *
             * y cualquier nivel:
             *
             * P48
             *   IVA
             *   Devolución IVA
             *   IAC
             *
             * P55
             *   82
             *      LEN
             *      VALUE
             *   9F26
             *      LEN
             *      VALUE
             *
             * P63
             *   QC
             *   QD
             *      ...
             *
             * Visa:
             *   DE104
             *      57
             *         83
             *
             * Reject:
             *   Reason Code
             *   Base I
             *      MTI
             *      Bitmap
             *      DE...
             */
            expandAll(tree);

            /*
             * SELECCIÓN DE UN ELEMENTO
             */
            tree.addTreeSelectionListener(
                    event -> {

                        DefaultMutableTreeNode selectedNode =
                                (DefaultMutableTreeNode)
                                        tree.getLastSelectedPathComponent();

                        /*
                         * Si no existe una selección válida,
                         * limpiar el inspector.
                         */
                        if (selectedNode == null) {

                            inspector.setText("");

                            return;
                        }

                        Object selectedObject =
                                selectedNode.getUserObject();

                        /*
                         * Solo mostrar detalle cuando el nodo
                         * corresponde realmente a un FieldNode.
                         */
                        if (selectedObject instanceof FieldNode field) {

                            inspector.setText(
                                    "Campo: "
                                            + field.id()

                                            + "\nNombre: "
                                            + field.name()

                                            + "\nValor: "
                                            + field.value()

                                            + "\nRepresentación original: "
                                            + field.original()

                                            + "\n\nMensaje: "
                                            + m.protocol()

                                            + " "
                                            + m.direction()

                                            + "\nOrigen: "
                                            + m.note()
                            );

                        } else {

                            /*
                             * Si seleccionas solamente la raíz
                             * HPDH REQUEST / VISA RESPONSE, etc.,
                             * no dejar información vieja.
                             */
                            inspector.setText(
                                    "Mensaje: "
                                            + m.protocol()

                                            + " "
                                            + m.direction()

                                            + "\nOrigen: "
                                            + m.note()
                            );
                        }
                    }
            );

            /*
             * SCROLL DEL ÁRBOL
             */
            JScrollPane scrollPane =
                    new JScrollPane(tree);

            box.add(
                    scrollPane,
                    BorderLayout.CENTER
            );
        }

        /*
         * AGREGAR AL PANEL HPDH/VISA
         */
        parent.add(box);
    }


    /*
     * =========================================================
     * EXPANDIR TODO EL ÁRBOL
     * =========================================================
     *
     * Es importante usar getRowCount() dinámicamente.
     *
     * Cuando expandimos una fila pueden aparecer nuevas filas.
     * El while continúa recorriendo esas nuevas filas hasta que
     * absolutamente todos los niveles estén abiertos.
     *
     * Por eso funciona también para:
     *
     * P55
     *   Tag
     *      LEN
     *      VALUE
     *
     * DE104
     *   57
     *      83
     *
     * etc.
     */
    private void expandAll(
            JTree tree
    ) {

        int row = 0;

        while (row < tree.getRowCount()) {

            tree.expandRow(row);

            row++;
        }
    }

    private DefaultMutableTreeNode node(FieldNode n) {
        var x = new DefaultMutableTreeNode(n);
        for (var c : n.children()) x.add(node(c));
        return x;
    }

    private JTextArea currentEv() {
        return switch (evTabs.getSelectedIndex()) {
            case 1 -> mark1Log;
            case 2 -> evV;
            case 3 -> evBH;
            default -> evH;
        };
    }

    private void findEv(boolean f) {
        JTextArea a = currentEv();
        String q = evidenceSearch.getText();
        if (q.isBlank()) return;
        String t = a.getText().toLowerCase(), n = q.toLowerCase();
        int from = f ? a.getSelectionEnd() : Math.max(0, a.getSelectionStart() - 1);
        int i = f ? t.indexOf(n, from) : t.lastIndexOf(n, from);
        if (i < 0) i = f ? t.indexOf(n) : t.lastIndexOf(n);
        if (i >= 0) a.select(i, i + q.length());
    }

    private void clear() {
        history.removeAll();
        request.removeAll();
        response.removeAll();
        mark1Log.setText("");
        seqM.clear();
        for (JTextArea a : List.of(evH, evV, evBH, evBV)) a.setText("");
        inspector.setText("");
        operationBanner.setText("Selecciona un caso");
        history.revalidate();
        history.repaint();
        request.revalidate();
        request.repaint();
        response.revalidate();
        response.repaint();
    }

    private static String nv(String s) {
        return s == null ? "No disponible" : s;
    }
}
