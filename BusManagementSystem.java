import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Bus Management System - Java DSA mini project with its own REST API.
 * Data structures: HashMap (bus lookup), array (seats), LinkedList as Queue (waiting list),
 * ArrayList (listing). Algorithm: merge sort (buses by fare).
 */
public class BusManagementSystem {

    static class Bus {
        final int id;
        final String source, destination;
        final int fare;
        final String[] seats;                              // seats[i] = passenger on seat i+1
        final Queue<String> waiting = new LinkedList<>();  // first come, first served

        Bus(int id, String source, String destination, int fare, int totalSeats) {
            this.id = id;
            this.source = source;
            this.destination = destination;
            this.fare = fare;
            this.seats = new String[totalSeats];
        }

        int freeSeats() {
            int count = 0;
            for (String s : seats) if (s == null) count++;
            return count;
        }

        String toJson() {
            return "{\"id\":" + id + ",\"source\":" + quote(source) + ",\"destination\":" + quote(destination)
                    + ",\"fare\":" + fare + ",\"totalSeats\":" + seats.length + ",\"freeSeats\":" + freeSeats()
                    + ",\"waiting\":" + waiting.size()
                    + ",\"seats\":" + names(Arrays.asList(seats))
                    + ",\"waitingList\":" + names(waiting) + "}";
        }
    }

    static final Map<Integer, Bus> buses = new HashMap<>();
    static int nextId = 1;

    // ---------- Core logic ----------

    static Bus addBus(String source, String destination, int fare, int seats) {
        Bus bus = new Bus(nextId++, source, destination, fare, seats);
        buses.put(bus.id, bus);
        return bus;
    }

    /** Returns the seat number, or 0 if the bus is full and the passenger joins the waiting list. */
    static int book(Bus bus, String name) {
        for (int i = 0; i < bus.seats.length; i++) {
            if (bus.seats[i] == null) {
                bus.seats[i] = name;
                return i + 1;
            }
        }
        bus.waiting.add(name);
        return 0;
    }

    /** Frees a seat and gives it to the first waiting passenger, if any. */
    static String cancel(Bus bus, int seat) {
        String next = bus.waiting.poll();
        bus.seats[seat - 1] = next;
        return next;
    }

    static List<Bus> mergeSortByFare(List<Bus> list) {
        if (list.size() <= 1) return list;
        int mid = list.size() / 2;
        List<Bus> left = mergeSortByFare(new ArrayList<>(list.subList(0, mid)));
        List<Bus> right = mergeSortByFare(new ArrayList<>(list.subList(mid, list.size())));
        List<Bus> result = new ArrayList<>();
        int i = 0, j = 0;
        while (i < left.size() && j < right.size())
            result.add(left.get(i).fare <= right.get(j).fare ? left.get(i++) : right.get(j++));
        while (i < left.size()) result.add(left.get(i++));
        while (j < right.size()) result.add(right.get(j++));
        return result;
    }

    // ---------- API layer ----------

    static class ApiException extends RuntimeException {
        final int status;
        ApiException(int status, String message) {
            super(message);
            this.status = status;
        }
    }

    static void handle(HttpExchange ex) throws IOException {
        if (ex.getRequestURI().getPath().equals("/") && ex.getRequestMethod().equals("GET")) {
            sendPage(ex);
            return;
        }
        int status = 200;
        String body;
        try {
            String method = ex.getRequestMethod();
            String path = ex.getRequestURI().getPath();
            Map<String, String> p = params(ex.getRequestURI().getRawQuery());

            if (path.equals("/buses") && method.equals("GET")) {
                List<Bus> list = new ArrayList<>(buses.values());
                list.sort(Comparator.comparingInt(b -> b.id));
                if ("fare".equals(p.get("sort"))) list = mergeSortByFare(list);
                StringJoiner json = new StringJoiner(",", "[", "]");
                for (Bus b : list) json.add(b.toJson());
                body = json.toString();
            } else if (path.equals("/buses") && method.equals("POST")) {
                Bus bus = addBus(text(p, "source"), text(p, "destination"),
                        number(p, "fare", 100000), number(p, "seats", 100));
                status = 201;
                body = bus.toJson();
            } else if (path.equals("/bookings") && method.equals("POST")) {
                Bus bus = findBus(p);
                String name = text(p, "name");
                int seat;
                if (p.containsKey("seat")) {                  // passenger picked a seat
                    seat = number(p, "seat", bus.seats.length);
                    if (bus.seats[seat - 1] != null) throw new ApiException(409, "Seat is already booked");
                    bus.seats[seat - 1] = name;
                } else {
                    seat = book(bus, name);
                }
                status = 201;
                body = seat > 0
                        ? "{\"status\":\"BOOKED\",\"busId\":" + bus.id + ",\"seat\":" + seat + "}"
                        : "{\"status\":\"WAITING\",\"busId\":" + bus.id + ",\"position\":" + bus.waiting.size() + "}";
            } else if (path.equals("/bookings") && method.equals("DELETE")) {
                Bus bus = findBus(p);
                int seat = number(p, "seat", bus.seats.length);
                if (bus.seats[seat - 1] == null) throw new ApiException(404, "Seat is not booked");
                String next = cancel(bus, seat);
                body = "{\"status\":\"CANCELLED\",\"seat\":" + seat
                        + ",\"reassignedTo\":" + (next == null ? "null" : quote(next)) + "}";
            } else {
                throw new ApiException(404, "Unknown route");
            }
        } catch (ApiException e) {
            status = e.status;
            body = "{\"error\":" + quote(e.getMessage()) + "}";
        } catch (IllegalArgumentException e) {
            status = 400;
            body = "{\"error\":\"Badly formed request\"}";
        }

        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(bytes);
        }
    }

    // ---------- Helpers ----------

    static String names(Collection<String> list) {
        StringJoiner json = new StringJoiner(",", "[", "]");
        for (String name : list) json.add(name == null ? "null" : quote(name));
        return json.toString();
    }

    /** Sends the web page (index.html, kept in the same folder as this program). */
    static void sendPage(HttpExchange ex) throws IOException {
        Path file = Path.of("index.html");
        boolean found = Files.exists(file);
        byte[] bytes = found ? Files.readAllBytes(file)
                : "index.html not found in this folder".getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", (found ? "text/html" : "text/plain") + "; charset=utf-8");
        ex.sendResponseHeaders(found ? 200 : 404, bytes.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(bytes);
        }
    }

    static Map<String, String> params(String query) {
        Map<String, String> map = new HashMap<>();
        if (query == null) return map;
        for (String pair : query.split("&")) {
            String[] kv = pair.split("=", 2);
            if (kv.length == 2)
                map.put(kv[0], URLDecoder.decode(kv[1], StandardCharsets.UTF_8).trim());
        }
        return map;
    }

    static String text(Map<String, String> p, String key) {
        String value = p.get(key);
        if (value == null || value.isEmpty()) throw new ApiException(400, "Missing parameter: " + key);
        return value;
    }

    static int number(Map<String, String> p, String key, int max) {
        try {
            int value = Integer.parseInt(text(p, key));
            if (value >= 1 && value <= max) return value;
        } catch (NumberFormatException ignored) {
            // falls through to the error below
        }
        throw new ApiException(400, key + " must be a number from 1 to " + max);
    }

    static Bus findBus(Map<String, String> p) {
        Bus bus = buses.get(number(p, "busId", Integer.MAX_VALUE));
        if (bus == null) throw new ApiException(404, "Bus not found");
        return bus;
    }

    static String quote(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            if (c == '"' || c == '\\') sb.append('\\').append(c);
            else if (c < 32) sb.append(String.format("\\u%04x", (int) c));
            else sb.append(c);
        }
        return sb.append('"').toString();
    }

    public static void main(String[] args) throws IOException {
        addBus("Mumbai", "Pune", 450, 32);
        addBus("Delhi", "Jaipur", 600, 32);
        addBus("Pune", "Nashik", 300, 2);   // small bus, to demo the waiting list

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 8080), 0);
        server.createContext("/", BusManagementSystem::handle);
        server.start();
        System.out.println("Server running at http://localhost:8080");
    }
}
