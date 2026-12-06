package ServerFramework;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.stream.Stream;

public class EchoServer extends AbstractServer {
    //Class variables *************************************************

    /**
     * The default port to listen on.
     */
    final public static int DEFAULT_PORT = 5555;

    private final Path uploads = Paths.get("uploads");

    //Constructors ****************************************************
    /**
     * Constructs an instance of the echo server.
     *
     * @param port The port number to connect on.
     */
    public EchoServer(int port) {
        super(port);

        try {
            Files.createDirectories(uploads);
            this.listen(); //Start listening for connections
        } catch (IOException ex) {
            System.out.println("ERROR - Could not start server: " + ex.getMessage());
        }
    }

    //Instance methods ************************************************
    /**
     * This method handles any messages received from the client.
     *
     * @param msg The message received from the client.
     * @param client The connection from which the message originated.
     */
    @Override
    public void handleMessageFromClient(Object msg, ConnectionToClient client) {
        System.out.println("Message received: " + msg + " from " + client);

        if (msg instanceof Envelope) {
            Envelope env = (Envelope) msg;
            handleEnvelopeCommand(env, client);
        } else {
            this.sendToAllClientsInRoom(msg, client);
        }
    }

    public void handleEnvelopeCommand(Envelope env, ConnectionToClient client) {
        String command = env.getCommand();

        if (command == null) {
            return;
        }

        if (command.equals("#ftpUpload") || command.equals("#ftplist")
                || command.equals("#ftpget")) {
            handleFileCommand(env, client);
            return;
        }

        if (command.equals("login")) {
            String userName = env.getArg1();
            userName = userName.trim();
            client.setInfo("userName", userName);
            client.setInfo("room", "lobby");
            this.sendToAllClients(userName + " has just joined.");
        } else if (command.equals("join")) {
            client.setInfo("room", env.getArg1());
            this.sendDirectlyToClient("You are now in " + env.getArg1(), client);
        } else if (command.equals("pm")) {
            String user = env.getArg1();
            String msg = env.getArg2().toString();

            msg = "From: " + client.getInfo("userName") + ":+" + msg;
            this.sendToAClient(msg, user);
        } else if (command.equals("yell")) {
            this.sendToAllClients(client.getInfo("userName") + " yelled:" + env.getArg1());
        } else if (command.equals("who")) {
            ArrayList<String> users = getUsers();
            env.setArg2(users);
            this.sendDirectlyToClient(env, client);
        }
    }

    /**
     * Handles a file request and replies only to the requesting client.
     *
     * @param env The upload, list, or download request.
     * @param client The client that sent the request.
     */
    private void handleFileCommand(Envelope env, ConnectionToClient client) {
        try {
            switch (env.getCommand()) {
                case "#ftpUpload": {
                    Path destination = getUploadPath(env.getArg1());

                    if (!(env.getArg2() instanceof byte[])) {
                        throw new IOException("Invalid file data.");
                    }

                    Files.write(destination, (byte[]) env.getArg2());
                    sendDirectlyToClient(new Envelope("#ftpUpload", env.getArg1(),
                            "Uploaded: " + env.getArg1()), client);
                    break;
                }

                case "#ftplist": {
                    ArrayList<String> files = new ArrayList<>();

                    try (Stream<Path> paths = Files.list(uploads)) {
                        paths.filter(path -> Files.isRegularFile(path)
                                && !Files.isSymbolicLink(path))
                                .forEach(path -> files.add(path.getFileName().toString()));
                    }

                    Collections.sort(files);
                    sendDirectlyToClient(new Envelope("#ftplist", "", files), client);
                    break;
                }

                case "#ftpget": {
                    Path requested = getUploadPath(env.getArg1());

                    if (!Files.isRegularFile(requested)) {
                        throw new IOException("File not found.");
                    }

                    byte[] data = Files.readAllBytes(requested);
                    sendDirectlyToClient(new Envelope("#ftpget", env.getArg1(), data),
                            client);
                    break;
                }

                default:
                    break;
            }
        } catch (IOException | InvalidPathException ex) {
            String message = ex instanceof InvalidPathException
                    ? "Invalid filename." : ex.getMessage();
            sendDirectlyToClient(new Envelope("#ftpError", env.getArg1(), message),
                    client);
        }
    }

    /**
     * Accepts a plain filename and resolves it inside the uploads folder.
     *
     * @param filename The filename sent by the client.
     * @return The path to the file inside uploads.
     * @throws IOException If the filename is invalid or points to a symbolic link.
     */
    private Path getUploadPath(String filename) throws IOException {
        if (filename == null || filename.trim().isEmpty()
                || filename.equals(".") || filename.equals("..")
                || filename.contains("/") || filename.contains("\\")
                || filename.contains(":")) {
            throw new IOException("Invalid filename.");
        }

        Path path = uploads.resolve(filename);
        if (Files.isSymbolicLink(path)) {
            throw new IOException("Invalid filename.");
        }

        return path;
    }

    public void sendDirectlyToClient(Object message, ConnectionToClient client) {
        try {
            client.sendToClient(message);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public ArrayList<String> getUsers() {
        ArrayList<String> users = new ArrayList<>();
        Thread[] clientThreadList = getClientConnections();

        for (int i = 0; i < clientThreadList.length; i++) {
            ConnectionToClient c2c = (ConnectionToClient) clientThreadList[i];
            Object user = c2c.getInfo("userName");
            if (user != null) {
                users.add(user.toString());
            }
        }

        return users;
    }

    public void sendToAClient(Object msg, String user) {
        Thread[] clientThreadList = getClientConnections();

        for (int i = 0; i < clientThreadList.length; i++) {
            try {
                ConnectionToClient target = (ConnectionToClient) clientThreadList[i];
                if (user.equals(target.getInfo("userName"))) {
                    target.sendToClient(msg);
                }
            } catch (Exception ex) {
                ex.printStackTrace();
            }
        }
    }

    public void sendToAllClientsInRoom(Object msg, ConnectionToClient client) {
        Thread[] clientThreadList = getClientConnections();
        Object room = client.getInfo("room");

        if (room == null) {
            return;
        }

        for (int i = 0; i < clientThreadList.length; i++) {
            try {
                ConnectionToClient target = (ConnectionToClient) clientThreadList[i];
                if (room.equals(target.getInfo("room"))) {
                    target.sendToClient(msg);
                }
            } catch (Exception ex) {
                ex.printStackTrace();
            }
        }
    }

    /**
     * This method overrides the one in the superclass. Called when the server
     * starts listening for connections.
     */
    @Override
    protected void serverStarted() {
        System.out.println("Server listening for connections on port " + getPort());
    }

    /**
     * This method overrides the one in the superclass. Called when the server
     * stops listening for connections.
     */
    @Override
    protected void serverStopped() {
        System.out.println("Server has stopped listening for connections.");
    }

    //Class methods ***************************************************
    /**
     * Creates the server instance.
     *
     * @param args The optional port number. Defaults to 5555.
     */
    public static void main(String[] args) {
        int port = DEFAULT_PORT;

        if (args.length > 0) {
            try {
                port = Integer.parseInt(args[0]);
            } catch (NumberFormatException ex) {
                System.out.println("Invalid port number: " + args[0]);
                return;
            }

            if (port < 1 || port > 65535) {
                System.out.println("Port must be between 1 and 65535.");
                return;
            }
        }

        new EchoServer(port);
    }

    protected void clientConnected(ConnectionToClient client) {
        System.out.println("<Client Connected:" + client + ">");
    }

    protected void clientDisconnected(ConnectionToClient client) {
        System.out.println("<Client disconected:" + client + ">");
    }

    synchronized protected void clientException(
            ConnectionToClient client, Throwable exception) {
        System.out.println("<Client disconected:" + client + " was removed from session>");
    }
}
//End of EchoServer class