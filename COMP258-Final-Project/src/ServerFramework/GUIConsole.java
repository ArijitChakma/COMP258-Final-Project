package ServerFramework;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;

public class GUIConsole extends JFrame implements ChatIF {
    private final JTextField hostField;
    private final JTextField portField;
    private final JTextField userField = new JTextField(12);
    private final JTextField messageField = new JTextField();
    private final JTextArea transcript = new JTextArea();
    private final JButton connectButton = new JButton("Connect");
    private final JButton disconnectButton = new JButton("Disconnect");
    private final JButton sendButton = new JButton("Send");
    private final JButton browseButton = new JButton("Browse...");
    private final JButton uploadButton = new JButton("Upload");
    private final JButton listButton = new JButton("Refresh");
    private final JButton downloadButton = new JButton("Download");
    private final JLabel selectedFileLabel = new JLabel("No file selected");
    private final JLabel connectionStatus = new JLabel("Disconnected");
    private final DefaultListModel<String> files = new DefaultListModel<>();
    private final JList<String> fileList = new JList<>(files);
    private final JFileChooser chooser = new JFileChooser();

    private ChatClient client;
    private Path selectedFile;
    private boolean busy;

    public GUIConsole(String host, int port) {
        super("COMP 258 Chat and File Transfer");
        hostField = new JTextField(host, 14);
        portField = new JTextField(Integer.toString(port), 5);
        setDefaultCloseOperation(EXIT_ON_CLOSE);

        JPanel root = new JPanel(new BorderLayout(10, 10));
        root.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        root.add(connectionPanel(), BorderLayout.NORTH);
        root.add(chatPanel(), BorderLayout.CENTER);
        root.add(filePanel(), BorderLayout.EAST);
        root.add(connectionStatus, BorderLayout.SOUTH);
        setContentPane(root);
        setMinimumSize(new Dimension(740, 420));
        setSize(880, 520);
        setLocationByPlatform(true);

        connectButton.addActionListener(event -> connect());
        disconnectButton.addActionListener(event -> disconnect());
        sendButton.addActionListener(event -> send(messageField.getText()));
        messageField.addActionListener(event -> send(messageField.getText()));
        browseButton.addActionListener(event -> browse());
        uploadButton.addActionListener(event -> upload());
        listButton.addActionListener(event -> refreshFiles());
        downloadButton.addActionListener(event -> download());
        fileList.addListSelectionListener(event -> updateControls());

        updateControls();
        setVisible(true);
    }

    private JPanel connectionPanel() {
        JPanel panel = new JPanel();
        panel.add(new JLabel("Host"));
        panel.add(hostField);
        panel.add(new JLabel("Port"));
        panel.add(portField);
        panel.add(new JLabel("Name"));
        panel.add(userField);
        panel.add(connectButton);
        panel.add(disconnectButton);
        return panel;
    }

    private JPanel chatPanel() {
        JPanel panel = new JPanel(new BorderLayout(6, 6));
        panel.setBorder(BorderFactory.createTitledBorder("Chat"));
        transcript.setEditable(false);
        transcript.setLineWrap(true);
        transcript.setWrapStyleWord(true);
        panel.add(new JScrollPane(transcript), BorderLayout.CENTER);

        JPanel entry = new JPanel(new BorderLayout(6, 0));
        entry.add(messageField, BorderLayout.CENTER);
        entry.add(sendButton, BorderLayout.EAST);
        panel.add(entry, BorderLayout.SOUTH);
        return panel;
    }

    private JPanel filePanel() {
        JPanel panel = new JPanel(new BorderLayout(6, 6));
        panel.setBorder(BorderFactory.createTitledBorder("Server files"));
        panel.setPreferredSize(new Dimension(270, 300));
        fileList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        panel.add(new JScrollPane(fileList), BorderLayout.CENTER);

        JPanel actions = new JPanel(new GridLayout(2, 2, 5, 5));
        actions.add(listButton);
        actions.add(downloadButton);
        actions.add(browseButton);
        actions.add(uploadButton);

        JPanel footer = new JPanel(new BorderLayout(0, 5));
        footer.add(selectedFileLabel, BorderLayout.NORTH);
        footer.add(actions, BorderLayout.SOUTH);
        panel.add(footer, BorderLayout.SOUTH);
        return panel;
    }

    private void connect() {
        String host = hostField.getText().strip();
        String user = userField.getText().strip();
        try {
            int port = Integer.parseInt(portField.getText().strip());
            if (host.isEmpty() || user.isEmpty() || port < 1 || port > 65535) {
                display("Enter a host, name, and port between 1 and 65535.");
                return;
            }
            connectToServer(host, port, user);
        } catch (NumberFormatException failure) {
            display("Enter a port between 1 and 65535.");
        }
    }

    public void connectToServer(String host, int port, String userName) {
        runTask("Connect", () -> new ChatClient(host, port, this, userName), connected -> {
            if (connected.isConnected()) {
                client = connected;
                files.clear();
                display("Connected to " + host + ":" + port + ".");
            } else {
                display("The server closed the connection.");
            }
        });
    }

    private void disconnect() {
        ChatClient connected = client;
        runTask("Disconnect", () -> {
            connected.closeConnection();
            return null;
        }, ignored -> {
            client = null;
            files.clear();
        });
    }

    public void send(String message) {
        if (message.isBlank()) {
            return;
        }
        ChatClient connected = client;
        if (connected == null || busy) {
            return;
        }
        messageField.setText("");
        if (message.strip().equals("#logoff")) {
            disconnect();
            return;
        }
        runTask("Send", () -> {
            connected.handleMessageFromClientUI(message);
            return null;
        }, ignored -> messageField.requestFocusInWindow());
    }

    private void browse() {
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            selectedFile = chooser.getSelectedFile().toPath();
            selectedFileLabel.setText(selectedFile.getFileName().toString());
            selectedFileLabel.setToolTipText(selectedFile.toAbsolutePath().toString());
            updateControls();
        }
    }

    private void upload() {
        ChatClient connected = client;
        Path file = selectedFile;
        runTask("Upload", () -> {
            connected.uploadFile(file.toFile());
            return null;
        }, ignored -> { });
    }

    private void refreshFiles() {
        ChatClient connected = client;
        runTask("Refresh", () -> {
            connected.requestFiles();
            return null;
        }, ignored -> { });
    }

    private void download() {
        ChatClient connected = client;
        String filename = fileList.getSelectedValue();
        runTask("Download", () -> {
            connected.downloadFile(filename);
            return null;
        }, ignored -> { });
    }

    private <T> void runTask(String action, Callable<T> task, Consumer<T> onSuccess) {
        if (busy) {
            return;
        }
        busy = true;
        updateControls();
        new SwingWorker<T, Void>() {
            @Override
            protected T doInBackground() throws Exception {
                return task.call();
            }

            @Override
            protected void done() {
                try {
                    onSuccess.accept(get());
                } catch (InterruptedException failure) {
                    Thread.currentThread().interrupt();
                    display(action + " interrupted.");
                } catch (ExecutionException failure) {
                    display(action + " failed: " + failure.getCause().getMessage());
                } finally {
                    busy = false;
                    if (client != null && !client.isConnected()) {
                        client = null;
                        files.clear();
                    }
                    updateControls();
                }
            }
        }.execute();
    }

    private void updateControls() {
        boolean connected = client != null;
        boolean ready = connected && !busy;
        connectButton.setEnabled(!connected && !busy);
        disconnectButton.setEnabled(ready);
        hostField.setEnabled(!connected && !busy);
        portField.setEnabled(!connected && !busy);
        userField.setEnabled(!connected && !busy);
        messageField.setEnabled(ready);
        sendButton.setEnabled(ready);
        browseButton.setEnabled(!busy);
        uploadButton.setEnabled(ready && selectedFile != null);
        listButton.setEnabled(ready);
        downloadButton.setEnabled(ready && fileList.getSelectedValue() != null);
        connectionStatus.setText(busy ? "Working..." : connected ? "Connected" : "Disconnected");
    }

    @Override
    public void display(String message) {
        SwingUtilities.invokeLater(() -> {
            transcript.append(message + System.lineSeparator());
            transcript.setCaretPosition(transcript.getDocument().getLength());
        });
    }

    @Override
    public void displayFiles(List<String> filenames) {
        SwingUtilities.invokeLater(() -> {
            String selected = fileList.getSelectedValue();
            files.clear();
            files.addAll(filenames);
            fileList.setSelectedValue(selected, true);
            updateControls();
        });
    }

    @Override
    public void connectionLost(ChatClient disconnected) {
        SwingUtilities.invokeLater(() -> {
            if (client == disconnected) {
                client = null;
                files.clear();
                display("The connection to the server was lost.");
                updateControls();
            }
        });
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new GUIConsole("127.0.0.1", ClientConsole.DEFAULT_PORT));
    }
}
