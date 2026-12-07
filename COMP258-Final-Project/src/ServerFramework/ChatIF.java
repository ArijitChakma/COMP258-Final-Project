package ServerFramework;

import java.util.List;

/**
 * This interface implements the abstract method used to display objects onto
 * the client or server UIs.
 */
public interface ChatIF {

    //Method that when overridden is used to display objects onto a UI.
    public abstract void display(String message);

    default void displayFiles(List<String> files) {
        for (String filename : files) {
            display(filename);
        }
    }
}
