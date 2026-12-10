# Bus Management System

A Java DSA mini project with its own REST API. It uses only the JDK, with no external libraries.

## Run

Requires Java 11 or later.

```
javac BusManagementSystem.java
java BusManagementSystem
```

Keep `index.html` in the same folder, then open http://localhost:8080 for the web page. The raw data is at `/buses`.

## API

| Method | Route | Parameters | Action |
|---|---|---|---|
| GET | /buses | sort=fare (optional) | List buses |
| POST | /buses | source, destination, fare, seats | Add a bus |
| POST | /bookings | busId, name, seat (optional) | Book a seat or join the waiting list |
| DELETE | /bookings | busId, seat | Cancel a booking |

Example:

```
curl -X POST "http://localhost:8080/bookings?busId=3&name=Asha"
```

## Data structures and algorithms

- HashMap: bus lookup by ID
- Array: seats on each bus
- Queue (LinkedList): waiting list, first come, first served
- Merge sort: buses sorted by fare

Data is stored in memory and resets when the program restarts.
