# Adventure Book

An interactive adventure book, built with Java, Spring Boot and Angular.

## Status

The game rules are in place: `backend/src/main/java/com/adventurebook/domain`. They are plain Java
and use nothing but the JDK. The API, the storage and the Angular client come next.

## Run the tests

Needs Java 21 and Maven.

```
cd backend
mvn test
```

## Assumptions

- Health cannot go above 10. The brief gives a starting value but no maximum.
- Reaching any ending alive is a win, because the books do not mark bad endings.
- The consequence of a choice comes before the move, so dying on the way to an ending is a loss.
- A book is also invalid when two sections share an id. This is not in the brief, but the next
  section would be ambiguous.
