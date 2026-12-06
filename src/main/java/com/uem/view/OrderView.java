package com.uem.view;

import com.uem.model.Article;
import com.uem.model.Order;
import com.uem.service.ExchangeRate;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.io.IOException;
import java.io.InputStream;

public class OrderView extends JFrame {
    private static final String ICON_RESOURCE = "app.png";

    private JTextField searchField = new JTextField(10);
    private JButton searchButton = new JButton("Search");
    private JTextArea resultArea = new JTextArea(14, 52);

    public OrderView() {
        setTitle("Order Management");
        loadIcon();

        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLayout(new BorderLayout(5, 5));

        resultArea.setEditable(false);
        resultArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));

        JPanel searchPanel = new JPanel(new FlowLayout(FlowLayout.LEFT));
        searchPanel.add(new JLabel("Order ID:"));
        searchPanel.add(searchField);
        searchPanel.add(searchButton);
        add(searchPanel, BorderLayout.NORTH);
        add(new JScrollPane(resultArea), BorderLayout.CENTER);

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

    /** @return id introducido por el usuario, sin espacios laterales */
    public String getSearchId() {
        return searchField.getText().trim();
    }

    /** El controlador lo usa para registrar su ActionListener. */
    public JButton getSearchButton() {
        return searchButton;
    }

    /** Muestra un aviso mientras se consulta el tipo de cambio y bloquea el botón. */
    public void setLoading(boolean loading) {
        searchButton.setEnabled(!loading);
        if (loading) {
            resultArea.setText("Getting EUR/USD exchange rate...");
        }
    }

    /**
     * Muestra el detalle del pedido en resultArea, con totales en EUR y USD.
     *
     * @param order pedido a mostrar; si es null se muestra "Order not found."
     * @param rate  tipo EUR/USD actual; si es null solo se muestran euros
     */
    public void displayOrder(Order order, ExchangeRate rate) {
        if (order == null) {
            resultArea.setText("Order not found.");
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
    }

    private static void appendTotal(StringBuilder sb, String label, double eur, ExchangeRate rate) {
        String usd = (rate != null) ? String.format("%12.2f", rate.toUsd(eur)) : String.format("%12s", "-");
        sb.append(String.format("%-18s %12.2f %s%n", label, eur, usd));
    }
}
