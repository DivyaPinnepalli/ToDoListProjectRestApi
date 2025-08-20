import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpExchange;

import java.io.*;
import java.net.InetSocketAddress;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.nio.charset.StandardCharsets;

public class Backend {
    // In-memory storage for todos
    private static List<Todo> todos = new ArrayList<>();
    private static AtomicInteger idCounter = new AtomicInteger(1);

    public static void main(String[] args) throws IOException {
        // Create HTTP server on port 8080
        HttpServer server = HttpServer.create(new InetSocketAddress(8080), 0);

        // Add CORS handler for browser compatibility
        server.createContext("/todos", new TodoHandler());
        server.setExecutor(null);
        
        System.out.println("🚀 TODO Server started at http://localhost:8080");
        System.out.println("📋 Available endpoints:");
        System.out.println("   GET    /todos      - Get all todos");
        System.out.println("   GET    /todos/{id} - Get todo by ID");
        System.out.println("   POST   /todos      - Create new todo");
        System.out.println("   PUT    /todos/{id} - Update todo");
        System.out.println("   DELETE /todos/{id} - Delete todo");
        System.out.println("\nPress Ctrl+C to stop the server");
        
        server.start();
    }

    // Todo Model Class
    static class Todo {
        int id;
        String title;
        boolean completed;

        Todo(int id, String title, boolean completed) {
            this.id = id;
            this.title = title;
            this.completed = completed;
        }

        @Override
        public String toString() {
            return String.format("Todo{id=%d, title='%s', completed=%s}", id, title, completed);
        }
    }

    // HTTP Request Handler
    static class TodoHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            // Add CORS headers for browser requests
            exchange.getResponseHeaders().add("Access-Control-Allow-Origin", "*");
            exchange.getResponseHeaders().add("Access-Control-Allow-Methods", "GET,POST,PUT,DELETE,OPTIONS");
            exchange.getResponseHeaders().add("Access-Control-Allow-Headers", "Content-Type");
            
            // Handle preflight OPTIONS request
            if ("OPTIONS".equals(exchange.getRequestMethod())) {
                exchange.sendResponseHeaders(200, -1);
                return;
            }

            String method = exchange.getRequestMethod();
            String path = exchange.getRequestURI().getPath();
            String[] pathParts = path.split("/");

            System.out.println("📨 " + method + " " + path);

            try {
                switch (method) {
                    case "GET":
                        handleGet(exchange, pathParts);
                        break;
                    case "POST":
                        handlePost(exchange, pathParts);
                        break;
                    case "PUT":
                        handlePut(exchange, pathParts);
                        break;
                    case "DELETE":
                        handleDelete(exchange, pathParts);
                        break;
                    default:
                        sendResponse(exchange, 405, "{\"error\":\"Method not allowed\"}");
                }
            } catch (Exception e) {
                System.err.println("❌ Error handling request: " + e.getMessage());
                sendResponse(exchange, 500, "{\"error\":\"Internal server error\"}");
            }
        }

        // Handle GET requests
        private void handleGet(HttpExchange exchange, String[] pathParts) throws IOException {
            if (pathParts.length == 2) {
                // GET /todos - Get all todos
                String response = todosToJson();
                sendResponse(exchange, 200, response);
                System.out.println("✅ Returned " + todos.size() + " todos");
            } else if (pathParts.length == 3) {
                // GET /todos/{id} - Get specific todo
                try {
                    int id = Integer.parseInt(pathParts[2]);
                    Todo todo = findById(id);
                    if (todo != null) {
                        sendResponse(exchange, 200, todoToJson(todo));
                        System.out.println("✅ Found todo: " + todo);
                    } else {
                        sendResponse(exchange, 404, "{\"error\":\"Todo not found\"}");
                        System.out.println("❌ Todo with id " + id + " not found");
                    }
                } catch (NumberFormatException e) {
                    sendResponse(exchange, 400, "{\"error\":\"Invalid ID format\"}");
                }
            } else {
                sendResponse(exchange, 400, "{\"error\":\"Invalid path\"}");
            }
        }

        // Handle POST requests
        private void handlePost(HttpExchange exchange, String[] pathParts) throws IOException {
            if (pathParts.length == 2) {
                // POST /todos - Create new todo
                String requestBody = readRequestBody(exchange);
                
                if (requestBody == null || requestBody.trim().isEmpty()) {
                    sendResponse(exchange, 400, "{\"error\":\"Request body cannot be empty\"}");
                    return;
                }

                // Simple JSON parsing for title
                String title = parseTitle(requestBody);
                if (title.isEmpty()) {
                    sendResponse(exchange, 400, "{\"error\":\"Title cannot be empty\"}");
                    return;
                }

                Todo newTodo = new Todo(idCounter.getAndIncrement(), title, false);
                todos.add(newTodo);
                
                sendResponse(exchange, 201, todoToJson(newTodo));
                System.out.println("✅ Created todo: " + newTodo);
            } else {
                sendResponse(exchange, 400, "{\"error\":\"Invalid path\"}");
            }
        }

        // Handle PUT requests
        private void handlePut(HttpExchange exchange, String[] pathParts) throws IOException {
            if (pathParts.length == 3) {
                try {
                    int id = Integer.parseInt(pathParts[2]);
                    Todo todo = findById(id);
                    
                    if (todo != null) {
                        String requestBody = readRequestBody(exchange);
                        String newTitle = parseTitle(requestBody);
                        
                        if (!newTitle.isEmpty()) {
                            String oldTitle = todo.title;
                            todo.title = newTitle;
                            sendResponse(exchange, 200, todoToJson(todo));
                            System.out.println("✅ Updated todo " + id + ": '" + oldTitle + "' → '" + newTitle + "'");
                        } else {
                            sendResponse(exchange, 400, "{\"error\":\"Title cannot be empty\"}");
                        }
                    } else {
                        sendResponse(exchange, 404, "{\"error\":\"Todo not found\"}");
                        System.out.println("❌ Todo with id " + id + " not found for update");
                    }
                } catch (NumberFormatException e) {
                    sendResponse(exchange, 400, "{\"error\":\"Invalid ID format\"}");
                }
            } else {
                sendResponse(exchange, 400, "{\"error\":\"Invalid path\"}");
            }
        }

        // Handle DELETE requests
        private void handleDelete(HttpExchange exchange, String[] pathParts) throws IOException {
            if (pathParts.length == 3) {
                try {
                    int id = Integer.parseInt(pathParts[2]);
                    Todo todo = findById(id);
                    
                    if (todo != null) {
                        todos.remove(todo);
                        sendResponse(exchange, 200, "{\"message\":\"Todo deleted successfully\"}");
                        System.out.println("✅ Deleted todo: " + todo);
                    } else {
                        sendResponse(exchange, 404, "{\"error\":\"Todo not found\"}");
                        System.out.println("❌ Todo with id " + id + " not found for deletion");
                    }
                } catch (NumberFormatException e) {
                    sendResponse(exchange, 400, "{\"error\":\"Invalid ID format\"}");
                }
            } else {
                sendResponse(exchange, 400, "{\"error\":\"Invalid path\"}");
            }
        }

        // Utility Methods
        private Todo findById(int id) {
            return todos.stream()
                    .filter(todo -> todo.id == id)
                    .findFirst()
                    .orElse(null);
        }

        private String todosToJson() {
            if (todos.isEmpty()) {
                return "[]";
            }
            
            StringBuilder sb = new StringBuilder("[");
            for (int i = 0; i < todos.size(); i++) {
                sb.append(todoToJson(todos.get(i)));
                if (i < todos.size() - 1) {
                    sb.append(",");
                }
            }
            sb.append("]");
            return sb.toString();
        }

        private String todoToJson(Todo todo) {
            return String.format(
                "{\"id\":%d,\"title\":\"%s\",\"completed\":%b}",
                todo.id, 
                todo.title.replace("\"", "\\\""), // Escape quotes
                todo.completed
            );
        }

        private String readRequestBody(HttpExchange exchange) throws IOException {
            InputStream inputStream = exchange.getRequestBody();
            ByteArrayOutputStream result = new ByteArrayOutputStream();
            byte[] buffer = new byte[1024];
            int length;
            
            while ((length = inputStream.read(buffer)) != -1) {
                result.write(buffer, 0, length);
            }
            
            return result.toString(StandardCharsets.UTF_8);
        }

        private String parseTitle(String requestBody) {
            // Simple JSON parsing - extract title value
            requestBody = requestBody.trim();
            
            // Handle simple string input (just the title)
            if (!requestBody.startsWith("{")) {
                return requestBody.replace("\"", "").trim();
            }
            
            // Handle JSON input like {"title":"Learn Java"}
            if (requestBody.contains("\"title\"")) {
                int titleStart = requestBody.indexOf("\"title\"");
                int colonIndex = requestBody.indexOf(":", titleStart);
                int valueStart = requestBody.indexOf("\"", colonIndex) + 1;
                int valueEnd = requestBody.indexOf("\"", valueStart);
                
                if (valueStart > 0 && valueEnd > valueStart) {
                    return requestBody.substring(valueStart, valueEnd);
                }
            }
            
            return requestBody.replace("\"", "").replace("{", "").replace("}", "").trim();
        }

        private void sendResponse(HttpExchange exchange, int statusCode, String response) throws IOException {
            exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
            byte[] responseBytes = response.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(statusCode, responseBytes.length);
            
            OutputStream outputStream = exchange.getResponseBody();
            outputStream.write(responseBytes);
            outputStream.close();
        }
    }
}