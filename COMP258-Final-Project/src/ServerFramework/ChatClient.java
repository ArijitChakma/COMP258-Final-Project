package ServerFramework;

import java.io.File;
import java.io.IOException;
import java.net.SocketException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

public class ChatClient extends AbstractClient {
    private final ChatIF clientUI;
    private String userName;

    public ChatClient(String host, int port, ChatIF clientUI) throws IOException {
        this(host, port, clientUI, "anonymous");
    }

    public ChatClient(String host, int port, ChatIF clientUI, String userName)
            throws IOException {
        super(host, port);
        this.clientUI = clientUI;
        setUserName(userName);
        login();
    }

    public String getUserName() {
        return userName;
    }

    public void setUserName(String userName) {
        this.userName = userName == null || userName.isBlank() ? "anonymous" : userName.strip();
    }

    private void login() throws IOException {
        openConnection();
        try {
            sendToServer(new Envelope("login", userName, ""));
        } catch (IOException failure) {
            try {
                closeConnection();
            } catch (IOException closeFailure) {
                failure.addSuppressed(closeFailure);
            }
            throw failure;
        }
    }

    public void uploadFile(File file) {
        try {
            String filename = file.getName();
            requireFilename(filename);
            sendFileRequest(new Envelope("#ftpUpload", filename, Files.readAllBytes(file.toPath())));
        } catch (IOException failure) {
            clientUI.display("Upload failed: " + failure.getMessage());
        }
    }

    public void requestFiles() {
        sendFileRequest(new Envelope("#ftplist", ""));
    }

    public void downloadFile(String filename) {
        try {
            requireFilename(filename);
            sendFileRequest(new Envelope("#ftpget", filename));
        } catch (IOException failure) {
            clientUI.display("Download failed: " + failure.getMessage());
        }
    }

    private void sendFileRequest(Envelope request) {
        try {
            sendToServer(request);
        } catch (IOException failure) {
            clientUI.display("Could not send file request: " + failure.getMessage());
        }
    }

    @Override
    public void handleMessageFromServer(Object message) {
        if (message instanceof Envelope envelope) {
            handleEvelopeFromServer(envelope);
        } else if (message != null) {
            clientUI.display(message.toString());
        }
    }

    public void handleEvelopeFromServer(Object message) {
        Envelope envelope = (Envelope) message;
        if (envelope.getCommand() == null) {
            return;
        }

        Object data = envelope.getArg2();
        switch (envelope.getCommand()) {
            case "who" -> {
                if (data instanceof List<?> users) {
                    users.forEach(user -> clientUI.display(String.valueOf(user)));
                }
            }
            case "#ftplist" -> displayFileList(data);
            case "#ftpget" -> saveDownloadedFile(envelope);
            case "#ftpUpload" -> {
                clientUI.display(String.valueOf(data));
                requestFiles();
            }
            case "#ftpError" -> clientUI.display("File transfer error: " + data);
            default -> { }
        }
    }

    private void displayFileList(Object data) {
        if (!(data instanceof List<?> items)) {
            clientUI.display("The server sent an invalid file list.");
            return;
        }
        ArrayList<String> filenames = new ArrayList<>();
        for (Object item : items) {
            if (!(item instanceof String filename)) {
                clientUI.display("The server sent an invalid file list.");
                return;
            }
            filenames.add(filename);
        }
        clientUI.displayFiles(filenames);
        if (filenames.isEmpty()) {
            clientUI.display("The server has no files.");
        }
    }

    private void saveDownloadedFile(Envelope envelope) {
        String filename = envelope.getArg1();
        try {
            requireFilename(filename);
            if (!(envelope.getArg2() instanceof byte[] contents)) {
                throw new IOException("The server sent invalid file contents.");
            }
            Path directory = Files.createDirectories(Path.of("downloads"));
            Path target = directory.resolve(filename);
            Path pending = Files.createTempFile(directory, ".download-", ".tmp");
            try {
                Files.write(pending, contents);
                Files.move(pending, target, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(pending);
            }
            clientUI.display("Downloaded: " + target.toAbsolutePath().normalize());
        } catch (IOException | IllegalArgumentException failure) {
            clientUI.display("Download failed: " + failure.getMessage());
        }
    }

    private static void requireFilename(String filename) throws IOException {
        if (filename == null || filename.isBlank() || filename.equals(".")
                || filename.equals("..") || filename.contains("/") || filename.contains("\\")
                || filename.contains(":") || filename.indexOf(0) >= 0
                || filename.endsWith(".") || filename.endsWith(" ")) {
            throw new IOException("Enter a valid filename.");
        }
    }

    public void handleMessageFromClientUI(String message) {
        if (message == null || message.isBlank()) {
            return;
        }
        if (message.startsWith("#")) {
            handleClientCommand(message);
            return;
        }
        try {
            sendToServer(message);
        } catch (IOException failure) {
            clientUI.display("Could not send message: " + failure.getMessage());
        }
    }

    public void handleClientCommand(String message) {
        String[] parts = message.strip().split("\\s+", 2);
        String argument = parts.length == 2 ? parts[1] : "";
        try {
            switch (parts[0]) {
                case "#quit" -> quit();
                case "#logoff" -> closeConnection();
                case "#login" -> {
                    if (isConnected()) {
                        clientUI.display("Already connected.");
                    } else {
                        login();
                    }
                }
                case "#setHost" -> {
                    requireDisconnected();
                    setHost(requireArgument(argument, "#setHost host"));
                }
                case "#setPort" -> {
                    requireDisconnected();
                    int port = Integer.parseInt(argument);
                    if (port < 1 || port > 65535) {
                        throw new IllegalArgumentException("Port must be between 1 and 65535.");
                    }
                    setPort(port);
                }
                case "#join", "#yell" -> sendToServer(new Envelope(parts[0].substring(1),
                        requireArgument(argument, parts[0] + " text"), ""));
                case "#pm" -> {
                    String[] pm = argument.split("\\s+", 2);
                    if (pm.length != 2 || pm[1].isBlank()) {
                        throw new IllegalArgumentException("Usage: #pm user message");
                    }
                    sendToServer(new Envelope("pm", pm[0], pm[1]));
                }
                case "#who" -> sendToServer(new Envelope("who", ""));
                case "#ftpUpload" -> uploadFile(new File(requireArgument(argument, "#ftpUpload path")));
                case "#ftplist" -> requestFiles();
                case "#ftpget" -> downloadFile(argument);
                default -> clientUI.display("Unknown command: " + parts[0]);
            }
        } catch (IOException | IllegalArgumentException failure) {
            clientUI.display(failure.getMessage());
        }
    }

    private void requireDisconnected() throws SocketException {
        if (isConnected()) {
            throw new SocketException("Disconnect before changing the server address.");
        }
    }

    private static String requireArgument(String argument, String usage) {
        if (argument.isBlank()) {
            throw new IllegalArgumentException("Usage: " + usage);
        }
        return argument;
    }

    public void quit() {
        try {
            closeConnection();
        } catch (IOException failure) {
            clientUI.display("Could not close connection: " + failure.getMessage());
        }
        System.exit(0);
    }

    @Override
    public void connectionClosed() {
        clientUI.display("Disconnected.");
    }

    @Override
    protected void connectionException(Exception exception) {
        clientUI.connectionLost(this);
    }
}
