package ServerFramework;

import java.util.ArrayList;
import java.util.List;

public interface ChatIF {
    void display(String message);

    default void displayFiles(List<String> files) {
        for (String filename : files) {
            display(filename);
        }
    }

    default void displayFiles(ArrayList<String> files) {
        displayFiles((List<String>) files);
    }

    default void connectionLost(ChatClient client) {
        display("The connection to the server was lost.");
    }
}
