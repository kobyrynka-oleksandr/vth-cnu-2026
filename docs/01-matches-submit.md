# Діаграма активності: POST /api/v1/matches/submit

Діаграма описує, як `match-analytics-service` приймає результат матчу,
перевіряє стан складу, розраховує рейтинг, архівує склад і зберігає матч.
Якщо збереження в БД не вдалося, виконується компенсація — розархівація складу.

![Activity Diagram POST /matches/submit](01-matches-submit.png)

## Код діаграми (PlantUML)
```plantuml
@startuml
title POST /api/v1/matches/submit — активність з компенсуючою транзакцією

|Frontend SPA|
start
:Надіслати POST /matches/submit\n(Authorization: Bearer, body);

|match-analytics-service|
if (Заголовок Authorization\nмає формат "Bearer ..."?) then (ні)
  :Відповісти 401 Unauthorized;
  |Frontend SPA|
  stop
else (так)
endif

|match-analytics-service|
:GET /api/v1/rosters/{id};
note right
  Клієнт з @Retryable:
  до 3 спроб, пауза 1 с, множник 2
end note

|roster-service|
:Повернути склад зі статусом\n(або 404);

|match-analytics-service|
if (Склад знайдено\nі roster-service доступний?) then (ні)
  :Відповісти 400\n(Roster not found / Could not verify);
  |Frontend SPA|
  stop
else (так)
endif

|match-analytics-service|
if (Статус = ARCHIVED?) then (так)
  :Відповісти 409 Conflict\n(матч уже зафіксовано);
  |Frontend SPA|
  stop
elseif (Статус ≠ LOCKED?) then (так)
  :Відповісти 400 Bad Request\n(склад має бути LOCKED);
  |Frontend SPA|
  stop
else (LOCKED)
endif

|match-analytics-service|
:POST /internal/v1/calculate-rating;

|rank-calculator-service|
:Обчислити deltaRR і tierStatus;

|match-analytics-service|
:Згенерувати matchId (UUID);
:POST /api/v1/rosters/{id}/archive;

|roster-service|
:Перевести склад у ARCHIVED\n(або 409, якщо вже ARCHIVED);

|match-analytics-service|
if (Архівацію виконано?) then (ні)
  if (Відповідь 409?) then (так)
    :Відповісти 409 Conflict;
  else (інша помилка)
    :Відповісти 400\n(Failed to archive roster);
  endif
  |Frontend SPA|
  stop
else (так)
endif

|match-analytics-service|
:Почати транзакцію в analytics_db;

|analytics_db|
:INSERT matches;
:INSERT match_players;

|match-analytics-service|
if (Транзакція успішна?) then (так)
  :Відповісти 200 OK\n{matchId, deltaRR, tierStatus};
  |Frontend SPA|
  :Показати результат матчу;
  stop
else (ні, збій БД)
  :Відкотити транзакцію;
  :POST /api/v1/rosters/{id}/unarchive\n(компенсація);

  |roster-service|
  :Повернути склад з ARCHIVED у LOCKED;

  |match-analytics-service|
  :Відповісти 500 Internal Server Error;
  note right
    Якщо unarchive теж не вдався,
    помилка лише логується
  end note
  |Frontend SPA|
  :Показати помилку;
  stop
endif
@enduml
```
## Пояснення гілок

| Умова | Відповідь |
|---|---|
| Немає або некоректний Bearer-токен | 401 |
| Склад не знайдено або roster-service недоступний | 400 |
| Склад ARCHIVED | 409 |
| Склад не LOCKED (наприклад, DRAFT) | 400 |
| Помилка архівації (не 409) | 400 |
| Збій запису в analytics_db | 500 з компенсацією `unarchive` |