package com.laker.postman.startup;

import com.laker.postman.collection.cli.CollectionCliCommand;
import com.laker.postman.functional.cli.FunctionalCliCommand;
import com.laker.postman.mock.cli.MockCliCommand;
import com.laker.postman.mcp.McpCliCommand;
import com.laker.postman.performance.cli.PerformanceCliCommand;

import java.io.PrintStream;
import java.util.List;
import java.util.OptionalInt;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Dispatches CLI arguments to the matching command before Swing starts.
 * <p>
 * Commands are created only when their arguments match, so a normal GUI launch does not pay for constructing
 * CLI commands (for example, the performance master command creates an HttpClient).
 */
public class AppCommandRouter {
    private final List<CliRoute> routes;

    public AppCommandRouter() {
        this(List.of(
                new CliRoute(PerformanceCliCommand::matches, () -> new PerformanceCliCommand()::run),
                new CliRoute(CollectionCliCommand::matches, () -> new CollectionCliCommand()::run),
                new CliRoute(FunctionalCliCommand::matches, () -> new FunctionalCliCommand()::run),
                new CliRoute(MockCliCommand::matches, () -> new MockCliCommand()::run),
                new CliRoute(McpCliCommand::matches, () -> new McpCliCommand()::run)
        ));
    }

    AppCommandRouter(List<CliRoute> routes) {
        this.routes = List.copyOf(routes);
    }

    public OptionalInt route(String[] args, PrintStream out, PrintStream err) {
        for (CliRoute route : routes) {
            if (route.matches().test(args)) {
                System.setProperty("java.awt.headless", "true");
                return OptionalInt.of(route.factory().get().run(args, out, err));
            }
        }
        return OptionalInt.empty();
    }

    @FunctionalInterface
    interface CliCommand {
        int run(String[] args, PrintStream out, PrintStream err);
    }

    /**
     * @param matches whether this command handles the given arguments
     * @param factory creates the command; called only after {@code matches} accepted the arguments
     */
    record CliRoute(Predicate<String[]> matches, Supplier<CliCommand> factory) {
    }
}
