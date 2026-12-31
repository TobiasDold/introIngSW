package com.uem.view;

import com.uem.model.Article;
import com.uem.model.Order;
import com.uem.service.ExchangeRate;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.function.Consumer;

/**
 * Ventana principal.
 * <pre>
 * +-----------+-------------------------------------------+
 * |           | Order ID: [____] [Search]     [New order] |  NORTH
 * |  Orders   +-------------------------------------------+
 * |  O001     |                                           |
 * |  O002     |  detalle del pedido (resultArea)          |  CENTER
 * |  ...      |                                           |
 * |           +-------------------------------------------+
 * |  (WEST)   |              [Edit order] [Delete order]  |  SOUTH
 * +-----------+-------------------------------------------+
 * </pre>
 */
public class OrderView extends JFrame {
    private static final String ICON_RESOURCE = "app.png";
    private static final String WELCOME_TEXT =
            "Select an order from the list or search it by ID to see its details.";

    private final JTextField searchField = new JTextField(10);
    private final JButton searchButton = new JButton("Search");
    private final JButton newOrderButton = new JButton("New order");
    private final JButton editButton = new JButton("Edit order");
    private final JButton deleteButton = new JButton("Delete order");
    private final JTextArea resultArea = new JTextArea(16, 56);

    private final DefaultListModel<String> orderIdsModel = new DefaultListModel<>();
    private final JList<String> orderIdList = new JList<>(orderIdsModel);
    private final JScrollPane orderIdScroll = new JScrollPane(orderIdList);

    private Consumer<String> orderSelectedListener = id -> { };
    /** Evita avisar al controlador cuando la selección de la lista la cambia el propio programa. */
    private boolean updatingList;

    public OrderView() {
        setTitle("Order Management");
        loadIcon();

        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLayout(new BorderLayout(5, 5));

        resultArea.setEditable(false);
        resultArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        resultArea.setText(WELCOME_TEXT);

        // Barra superior: búsqueda a la izquierda, alta de pedido a la derecha
        JPanel searchPanel = new JPanel(new FlowLayout(FlowLayout.LEFT));
        searchPanel.add(new JLabel("Order ID:"));
        searchPanel.add(searchField);
        searchPanel.add(searchButton);
        JPanel topPanel = new JPanel(new BorderLayout());
        topPanel.add(searchPanel, BorderLayout.WEST);
        JPanel createPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        createPanel.add(newOrderButton);
        topPanel.add(createPanel, BorderLayout.EAST);

        // Lista de ids (primera pantalla): un clic muestra el detalle
        orderIdList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        orderIdList.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        orderIdList.setVisibleRowCount(16);
        orderIdList.setFixedCellWidth(110);
        orderIdList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && !updatingList && orderIdList.getSelectedValue() != null) {
                orderSelectedListener.accept(orderIdList.getSelectedValue());
            }
        });
        orderIdScroll.setBorder(BorderFactory.createTitledBorder("Orders"));

        // Acciones sobre el pedido mostrado en el detalle
        JPanel detailActions = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        detailActions.add(editButton);
        detailActions.add(deleteButton);
        setDetailActionsEnabled(false);

        JPanel detailPanel = new JPanel(new BorderLayout());
        detailPanel.add(new JScrollPane(resultArea), BorderLayout.CENTER);
        detailPanel.add(detailActions, BorderLayout.SOUTH);

        add(topPanel, BorderLayout.NORTH);
        add(orderIdScroll, BorderLayout.WEST);
        add(detailPanel, BorderLayout.CENTER);

        // Pulsar Enter en el campo de texto equivale a pulsar Search
        getRootPane().setDefaultButton(searchButton);

        pack();
        setLocationRelativeTo(null); // centrar ventana
        setVisible(true);
    }

    /** Icono de la ventana y de la barra de tareas, leído del classpath (funciona dentro del .jar). */
    private void loadIcon() {
        try (InputStream is = getClass().getClassLoader().getResourceAsStream(ICON_RESOURCE)) {
            if (is != null) {
                Image icon = ImageIO.read(is);
                setIconImage(icon);
                // Dock de macOS / barra de tareas cuando la plataforma lo soporta
                if (Taskbar.isTaskbarSupported()
                        && Taskbar.getTaskbar().isSupported(Taskbar.Feature.ICON_IMAGE)) {
                    Taskbar.getTaskbar().setIconImage(icon);
                }
            }
        } catch (IOException | UnsupportedOperationException | SecurityException e) {
            // Sin icono la app sigue funcionando
        }
    }

    // ------------------------------------------------------------------ búsqueda

    /** @return id introducido por el usuario, sin espacios laterales */
    public String getSearchId() {
        return searchField.getText().trim();
    }

    public void setSearchId(String id) {
        searchField.setText(id);
    }

    /** El controlador lo usa para registrar su ActionListener. */
    public JButton getSearchButton() {
        return searchButton;
    }

    public JButton getNewOrderButton() {
        return newOrderButton;
    }

    public JButton getEditButton() {
        return editButton;
    }

    public JButton getDeleteButton() {
        return deleteButton;
    }

    // ------------------------------------------------------------------ lista de ids

    /** Se invoca con el id cuando el usuario selecciona un pedido en la lista. */
    public void setOrderSelectedListener(Consumer<String> listener) {
        this.orderSelectedListener = (listener != null) ? listener : id -> { };
    }

    /** Sustituye el contenido de la lista de ids (tras cargar, crear o borrar pedidos). */
    public void setOrderIds(List<String> ids) {
        String selected = orderIdList.getSelectedValue();
        updatingList = true;
        try {
            orderIdsModel.clear();
            ids.forEach(orderIdsModel::addElement);
            if (selected != null && ids.contains(selected)) {
                orderIdList.setSelectedValue(selected, true);
            }
        } finally {
            updatingList = false;
        }
        ((javax.swing.border.TitledBorder) orderIdScroll.getBorder())
                .setTitle("Orders (" + ids.size() + ")");
        orderIdScroll.repaint();
    }

    /** Marca un id en la lista (o quita la selección si es null) sin disparar el listener. */
    public void selectOrderId(String id) {
        updatingList = true;
        try {
            if (id == null) {
                orderIdList.clearSelection();
            } else {
                orderIdList.setSelectedValue(id, true);
            }
        } finally {
            updatingList = false;
        }
    }

    // ------------------------------------------------------------------ detalle

    /** Editar/Borrar solo tienen sentido cuando hay un pedido en el detalle. */
    public void setDetailActionsEnabled(boolean enabled) {
        editButton.setEnabled(enabled);
        deleteButton.setEnabled(enabled);
    }

    /** Muestra un aviso mientras se consulta el tipo de cambio y bloquea los botones. */
    public void setLoading(boolean loading) {
        searchButton.setEnabled(!loading);
        newOrderButton.setEnabled(!loading);
        if (loading) {
            setDetailActionsEnabled(false);
            resultArea.setText("Getting EUR/USD exchange rate...");
        }
    }

    /** Muestra un texto en el área de detalle y desactiva Editar/Borrar. */
    public void showMessage(String message) {
        setDetailActionsEnabled(false);
        resultArea.setText(message);
    }

    /**
     * Muestra el detalle del pedido en resultArea, con totales en EUR y USD.
     *
     * @param order pedido a mostrar; si es null se muestra "Order not found."
     * @param rate  tipo EUR/USD actual; si es null solo se muestran euros
     */
    public void displayOrder(Order order, ExchangeRate rate) {
        if (order == null) {
            showMessage("Order not found.");
            return;
        }

        StringBuilder sb = new StringBuilder();
        sb.append("Order ID: ").append(order.getId()).append('\n');
        sb.append("------------------------------------------------\n");
        for (Article a : order.getArticles()) {
            sb.append(String.format("%-22s x%-3d %10.2f EUR  (-%.0f%%)%n",
                    a.getName(), a.getQuantity(), a.getGrossAmount(), a.getDiscount()));
        }
        sb.append("------------------------------------------------\n");
        sb.append(String.format("%-18s %12s %12s%n", "", "EUR", "USD"));
        appendTotal(sb, "Gross total:", order.getGrossTotal(), rate);
        appendTotal(sb, "Discounted total:", order.getDiscountedTotal(), rate);
        sb.append('\n');
        if (rate != null) {
            sb.append(String.format("1 EUR = %.4f USD (ECB, %s)%n",
                    rate.rate(), rate.date() != null ? rate.date() : "today"));
        } else {
            sb.append("USD not available: exchange rate service unreachable.\n");
        }

        resultArea.setText(sb.toString());
        resultArea.setCaretPosition(0); // scroll al inicio
        setDetailActionsEnabled(true);
    }

    private static void appendTotal(StringBuilder sb, String label, double eur, ExchangeRate rate) {
        String usd = (rate != null) ? String.format("%12.2f", rate.toUsd(eur)) : String.format("%12s", "-");
        sb.append(String.format("%-18s %12.2f %s%n", label, eur, usd));
    }

    // ------------------------------------------------------------------ diálogos

    /** Pide confirmación antes de borrar. @return true si el usuario acepta */
    public boolean confirmDelete(String id) {
        int answer = JOptionPane.showConfirmDialog(this,
                "Delete order " + id + "?\nThis cannot be undone.",
                "Delete order", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        return answer == JOptionPane.YES_OPTION;
    }

    public void showError(String message) {
        JOptionPane.showMessageDialog(this, message, "Order Management", JOptionPane.ERROR_MESSAGE);
    }
}
