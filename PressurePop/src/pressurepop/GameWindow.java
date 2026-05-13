package pressurepop;

import javax.swing.*;
import java.awt.*;

/**
 * The top-level JFrame window.
 * Keeps it thin — just sets up the window and drops in the GamePanel.
 */
public class GameWindow extends JFrame {

    public GameWindow() {
        super("Pressure Pop");

        // Close the app when the window is closed
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        // Fixed size — same feel as the HTML version
        setResizable(false);

        // Add the main panel
        GamePanel panel = new GamePanel();
        add(panel);

        // Pack sizes the window to the panel's preferred size (420x780)
        pack();

        // Center on screen
        setLocationRelativeTo(null);

        setVisible(true);
    }
}