package com.github.romanqed.shortener.ui;

import com.github.romanqed.shortener.core.model.Link;
import com.github.romanqed.shortener.core.service.Follower;
import com.github.romanqed.shortener.core.service.LinkService;
import com.github.romanqed.shortener.core.service.UserService;

import java.io.PrintStream;
import java.net.URI;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Scanner;
import java.util.UUID;

public final class ConsoleApplication {
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter
            .ofPattern("dd.MM.yyyy HH:mm:ss")
            .withZone(ZoneId.systemDefault());
    private static final String PREFIX = "short://";

    private static final String HELP = """
            Available commands:
              create <url> [limit]   Create a short link
              open <id>              Open a link in browser
              info <id>              Display link information
              list                   List your links
              limit <id> <value>     Change link visit limit
              delete <id>            Delete a link
              user <uuid>            Switch to an existing user
              whoami                 Display current user ID
              logout                 Clear current user session
              help                   Display this message
              exit                   Exit the application
            
            Examples:
              create https://github.com 10
              open aBc123
              short://aBc123
              limit aBc123 20
            
            A new user is automatically registered on the first
            link creation if no user is currently selected.
            """;

    private final UserService users;
    private final LinkService links;
    private final Follower follower;
    private final int defaultLimit;

    private UUID current;

    public ConsoleApplication(UserService users, LinkService links, Follower follower, int defaultLimit) {
        this.users = users;
        this.links = links;
        this.follower = follower;
        this.defaultLimit = defaultLimit;
    }

    private static String extractId(String value) {
        return value.startsWith(PREFIX) ? value.substring(PREFIX.length()) : value;
    }

    private static void checkArgs(String[] args, int count, String usage) {
        if (args.length != count + 1) {
            throw new IllegalArgumentException("Usage: " + usage);
        }
    }

    private static void printLink(PrintStream out, Link link) {
        out.printf("""
                        Link:       %s%s
                        URL:        %s
                        Owner:      %s
                        Visits:     %d/%d
                        Expires at: %s
                        Exhausted:  %s
                        
                        """, PREFIX,
                link.id(),
                link.url(),
                link.owner(),
                link.visits(),
                link.limit(),
                link.expiresAt(),
                link.exhausted() ? "yes" : "no"
        );
    }

    private UUID requireUser() {
        if (this.current == null) {
            throw new IllegalStateException("No user selected. Use 'user' or 'create'");
        }
        return this.current;
    }

    private UUID ensureUser(PrintStream out) {
        if (this.current == null) {
            var user = this.users.register();
            this.current = UUID.fromString(user.getId());
            out.println("New user registered: " + this.current);
            out.println("Save this ID to access your links later.");
        }
        return this.current;
    }

    private void create(String[] args, PrintStream out) {
        if (args.length < 2 || args.length > 3) {
            throw new IllegalArgumentException("Usage: create <url> [limit]");
        }
        var uri = URI.create(args[1]);
        var limit = args.length == 3 ? Integer.parseInt(args[2]) : this.defaultLimit;
        var owner = this.ensureUser(out);
        var link = this.links.create(owner, uri, limit);
        out.println("Link created:");
        printLink(out, link);
    }

    private void open(String[] args) {
        checkArgs(args, 1, "open <id>");
        this.links.follow(extractId(args[1]), this.follower);
    }

    private void info(String[] args, PrintStream out) {
        checkArgs(args, 1, "info <id>");
        var link = this.links.get(extractId(args[1]));
        if (link == null) {
            throw new IllegalArgumentException("Invalid link id");
        }
        printLink(out, link);
    }

    private void list(String[] args, PrintStream out) {
        checkArgs(args, 0, "list");
        var owner = this.requireUser();
        var iterator = this.links.getByOwner(owner).iterator();
        if (!iterator.hasNext()) {
            out.println("No links found");
            return;
        }
        while (iterator.hasNext()) {
            printLink(out, iterator.next());
        }
    }

    private void limit(String[] args, PrintStream out) {
        checkArgs(args, 2, "limit <id> <value>");
        var owner = this.requireUser();
        var id = extractId(args[1]);
        var limit = Integer.parseInt(args[2]);
        this.links.changeLimit(id, owner, limit);
        out.println("Link limit updated");
    }

    private void delete(String[] args, PrintStream out) {
        checkArgs(args, 1, "delete <id>");
        var owner = this.requireUser();
        var id = extractId(args[1]);
        this.links.delete(id, owner);
        out.println("Link deleted");
    }

    private void user(String[] args, PrintStream out) {
        checkArgs(args, 1, "user <uuid>");
        var id = UUID.fromString(args[1]);
        var user = this.users.login(id);
        this.current = id;
        out.println("Current user: " + id);
        out.println("Registered: " + DATE_FORMAT.format(user.createdAt()));
    }

    private void whoami(String[] args, PrintStream out) {
        checkArgs(args, 0, "whoami");
        if (this.current == null) {
            out.println("No user selected");
            return;
        }
        out.println("Current user: " + this.current);
    }

    private void logout(String[] args, PrintStream out) {
        checkArgs(args, 0, "logout");
        this.current = null;
        out.println("User session cleared");
    }

    private boolean execute(String line, PrintStream out) {
        var args = line.split("\\s+");
        switch (args[0]) {
            case "create" -> this.create(args, out);
            case "open" -> this.open(args);
            case "info" -> this.info(args, out);
            case "list" -> this.list(args, out);
            case "limit" -> this.limit(args, out);
            case "delete" -> this.delete(args, out);
            case "user" -> this.user(args, out);
            case "whoami" -> this.whoami(args, out);
            case "logout" -> this.logout(args, out);
            case "help" -> {
                checkArgs(args, 0, "help");
                out.println(HELP);
            }
            case "exit" -> {
                checkArgs(args, 0, "exit");
                return false;
            }
            default -> {
                // Allow direct input of a short link or its ID.
                if (args.length != 1) {
                    throw new IllegalArgumentException("Unknown command: " + args[0]);
                }
                this.links.follow(extractId(args[0]), this.follower);
            }
        }
        return true;
    }

    public void run(Scanner scanner, PrintStream out) {
        out.println("URL Shortener");
        out.println("Type 'help' to display available commands.");
        while (true) {
            out.print("> ");
            out.flush();
            if (!scanner.hasNextLine()) {
                break;
            }
            var line = scanner.nextLine().strip();
            if (line.isEmpty()) {
                continue;
            }
            try {
                if (!this.execute(line, out)) {
                    break;
                }
            } catch (RuntimeException e) {
                out.println("Error: " + e.getMessage());
            }
        }
        out.println("Goodbye!");
    }

    public void run() {
        this.run(new Scanner(System.in), System.out);
    }
}