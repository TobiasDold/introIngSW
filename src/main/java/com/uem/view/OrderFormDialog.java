package com.uem.view;

import com.uem.model.Article;
import com.uem.model.Order;

import javax.swing.*;
import javax.swing.table.AbstractTableModel;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Formulario modal de pedido. Se usa en dos modos:
 * <ul>
 *   <li><b>Crear</b>: id y todas las columnas editables; se pueden añadir y quitar artículos.</li>
 *   <li><b>Editar</b>: id, nombre y precio de solo lectura; solo cambian cantidad y descuento.</li>
 * </ul>
 * La vista no conoce el repositorio: al pulsar Save llama a {@code onSave}, que devuelve
 * {@code null} si se guardó o un mensaje de error (el diálogo sigue abierto para corregirlo).
 */
public class OrderFormDialog extends JDialog {

    private final boolean editMode;
    private final JTextField idField = new JTextField(12);
    private final ArticleTableModel tableModel;
    private final JTable table;
    private final JLabel totalLabel = new JLabel();
    private final Function<Order, String> onSave;
    private boolean saved;

    private OrderFormDialog(Frame owner, String title, boolean editMode, String id,
                            List<Article> articles, Function<Order, String> onSave) {
        super(owner, title, true);
        this.editMode = editMode;
        this.onSave = onSave;
        this.tableModel = new ArticleTableModel(articles, editMode);
        this.table = new JTable(tableModel);
        buildUi(id);
    }

    /**
     * Abre el formulario de alta.
     *
     * @param suggestedId id propuesto (el usuario puede cambiarlo)
     * @return true si el pedido se guardó
     */
    public static boolean showCreate(Frame owner, String suggestedId, Function<Order, String> onSave) {
        List<Article> initial = List.of(new Article("", 1, 0.0, 0.0));
        OrderFormDialog dialog = new OrderFormDialog(owner, "New order", false, suggestedId, initial, onSave);
        dialog.setVisible(true); // bloquea hasta que se cierra (modal)
        return dialog.saved;
    }

    /**
     * Abre el formulario de edición (solo cantidad y descuento).
     *
     * @return true si los cambios se guardaron
     */
    public static boolean showEdit(Frame owner, Order order, Function<Order, String> onSave) {
        OrderFormDialog dialog = new OrderFormDialog(owner, "Edit order " + order.getId(), true,
                order.getId(), order.getArticles(), onSave);
        dialog.setVisible(true);
        return dialog.saved;
    }

    private void buildUi(String id) {
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setLayout(new BorderLayout(5, 5));

        JPanel idPanel = new JPanel(new FlowLayout(FlowLayout.LEFT));
        idPanel.add(new JLabel("Order ID:"));
        idField.setText(id);
        idField.setEditable(!editMode);
        idPanel.add(idField);
        if (editMode) {
            idPanel.add(new JLabel("  (only quantity and discount can be changed)"));
        }

        table.setRowHeight(22);
        table.setFillsViewportHeight(true);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getTableHeader().setReorderingAllowed(false);
        // Al perder el foco se confirma la celda en edición (evita perder lo último tecleado)
        table.putClientProperty("terminateEditOnFocusLost", Boolean.TRUE);
        table.getColumnModel().getColumn(0).setPreferredWidth(200);
        JScrollPane tableScroll = new JScrollPane(table);
        tableScroll.setPreferredSize(new Dimension(560, 180));

        JPanel rowButtons = new JPanel(new FlowLayout(FlowLayout.LEFT));
        if (!editMode) {
            JButton addRow = new JButton("Add article");
            JButton removeRow = new JButton("Remove article");
            addRow.addActionListener(e -> {
                stopEditing();
                tableModel.addRow();
                int last = tableModel.getRowCount() - 1;
                table.setRowSelectionInterval(last, last);
                if (table.editCellAt(last, 0) && table.getEditorComponent() != null) {
                    table.getEditorComponent().requestFocusInWindow();
                }
            });
            removeRow.addActionListener(e -> removeSelectedRow());
            rowButtons.add(addRow);
            rowButtons.add(removeRow);
        }
        rowButtons.add(Box.createHorizontalStrut(20));
        rowButtons.add(totalLabel);
        tableModel.addTableModelListener(e -> updateTotal());
        updateTotal();

        JButton saveButton = new JButton("Save");
        JButton cancelButton = new JButton("Cancel");
        saveButton.addActionListener(e -> save());
        cancelButton.addActionListener(e -> dispose());
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        actions.add(saveButton);
        actions.add(cancelButton);

        JPanel south = new JPanel(new BorderLayout());
        south.add(rowButtons, BorderLayout.WEST);
        south.add(actions, BorderLayout.EAST);

        add(idPanel, BorderLayout.NORTH);
        add(tableScroll, BorderLayout.CENTER);
        add(south, BorderLayout.SOUTH);
        getRootPane().setDefaultButton(saveButton);

        pack();
        setLocationRelativeTo(getOwner());
    }

    private void removeSelectedRow() {
        stopEditing();
        int row = table.getSelectedRow();
        if (row < 0) {
            showError("Select the article to remove.");
            return;
        }
        tableModel.removeRow(row);
    }

    /** Confirma la celda en edición. @return false si el valor tecleado no es un número válido */
    private boolean stopEditing() {
        return !table.isEditing() || table.getCellEditor().stopCellEditing();
    }

    private void updateTotal() {
        double total = 0;
        for (Article a : tableModel.toArticlesLenient()) {
            total += a.getQuantity() * a.getPrice() * (1 - a.getDiscount() / 100.0);
        }
        totalLabel.setText(String.format("Discounted total: %.2f EUR", total));
    }

    private void save() {
        if (!stopEditing()) {
            showError("Invalid number in the table. Please correct the highlighted cell.");
            return;
        }
        Order order;
        try {
            order = new Order(idField.getText().trim(), tableModel.toArticles());
        } catch (IllegalArgumentException e) {
            showError(e.getMessage());
            return;
        }
        String error = onSave.apply(order);
        if (error != null) {
            showError(error); // el formulario sigue abierto para corregir
            return;
        }
        saved = true;
        dispose();
    }

    private void showError(String message) {
        JOptionPane.showMessageDialog(this, message, getTitle(), JOptionPane.ERROR_MESSAGE);
    }

    /** Modelo de la tabla de artículos: Name | Quantity | Unit price (EUR) | Discount (%). */
    static final class ArticleTableModel extends AbstractTableModel {
        static final int NAME = 0, QUANTITY = 1, PRICE = 2, DISCOUNT = 3;
        private static final String[] COLUMNS = {"Name", "Quantity", "Unit price (EUR)", "Discount (%)"};
        private static final Class<?>[] TYPES = {String.class, Integer.class, Double.class, Double.class};

        private final List<Object[]> rows = new ArrayList<>();
        private final boolean editMode;

        ArticleTableModel(List<Article> articles, boolean editMode) {
            this.editMode = editMode;
            for (Article a : articles) {
                rows.add(new Object[]{a.getName(), a.getQuantity(), a.getPrice(), a.getDiscount()});
            }
        }

        void addRow() {
            rows.add(new Object[]{"", 1, 0.0, 0.0});
            fireTableRowsInserted(rows.size() - 1, rows.size() - 1);
        }

        void removeRow(int row) {
            rows.remove(row);
            fireTableRowsDeleted(row, row);
        }

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return COLUMNS.length;
        }

        @Override
        public String getColumnName(int column) {
            return COLUMNS[column];
        }

        @Override
        public Class<?> getColumnClass(int column) {
            return TYPES[column]; // JTable usa editores numéricos para Integer/Double
        }

        @Override
        public boolean isCellEditable(int row, int column) {
            return !editMode || column == QUANTITY || column == DISCOUNT;
        }

        @Override
        public Object getValueAt(int row, int column) {
            return rows.get(row)[column];
        }

        @Override
        public void setValueAt(Object value, int row, int column) {
            rows.get(row)[column] = value;
            fireTableCellUpdated(row, column);
        }

        /**
         * Convierte las filas en artículos.
         *
         * @throws IllegalArgumentException si hay celdas vacías (las reglas de negocio se validan después)
         */
        List<Article> toArticles() {
            List<Article> articles = new ArrayList<>();
            for (int i = 0; i < rows.size(); i++) {
                Object[] r = rows.get(i);
                for (int c = 0; c < COLUMNS.length; c++) {
                    if (r[c] == null) {
                        throw new IllegalArgumentException(
                                "Article " + (i + 1) + ": " + COLUMNS[c].toLowerCase() + " is required.");
                    }
                }
                articles.add(new Article(((String) r[NAME]).trim(), (Integer) r[QUANTITY],
                        (Double) r[PRICE], (Double) r[DISCOUNT]));
            }
            return articles;
        }

        /** Igual que {@link #toArticles()} pero tratando las celdas vacías como 0 (para el total en vivo). */
        List<Article> toArticlesLenient() {
            List<Article> articles = new ArrayList<>();
            for (Object[] r : rows) {
                articles.add(new Article("", r[QUANTITY] == null ? 0 : (Integer) r[QUANTITY],
                        r[PRICE] == null ? 0.0 : (Double) r[PRICE],
                        r[DISCOUNT] == null ? 0.0 : (Double) r[DISCOUNT]));
            }
            return articles;
        }
    }
}
