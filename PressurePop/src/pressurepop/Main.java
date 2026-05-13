package pressurepop;

import javax.swing.SwingUtilities;

/**
 * Entry point for Pressure Pop.
 *
 * To compile & run from the project root:
 * javac -d out src/pressurepop/*.java
 * java -cp out pressurepop.Main
 *
 * To build a runnable JAR:
 * jar cfe PressurePop.jar pressurepop.Main -C out .
 * java -jar PressurePop.jar
 */
public class Main {

    public static void main(String[] args) {
        // All Swing UI must be created on the Event Dispatch Thread (EDT).
        // SwingUtilities.invokeLater() schedules this safely.
        SwingUtilities.invokeLater(GameWindow::new);
    }
}
