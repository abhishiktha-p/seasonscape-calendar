# Interactive Calendar

A custom-drawn desktop calendar with smooth month transitions, dark and light themes, automatic local event saving, and 12 interactive animated seasonal scenes.

<img width="1920" height="1020" alt="Calendar" src="https://github.com/user-attachments/assets/c15c2513-7c16-4eb9-a3e0-228c512fd61a" />

## Features

- **Month Grid & Transitions** — Smooth slide animations between months, today highlighting, weekend shading, and event markers.
- **Event Management** — Add multiple events per day with optional times (`HH:mm`) and color-coded categories (`Work`, `Personal`, `Health`, `Social`), then edit or delete them directly.
- **Automatic Local Persistence** — Saves events locally in a tab-separated file so your schedule carries over between sessions.
- **Theme Switching** — Toggle between a dark slate palette and a light parchment palette with gold accents.
- **Interactive Seasonal Scenes** — Twelve monthly scenes in the side panel featuring drifting clouds, swaying grass, sky/sun/moon/star transitions, mist, weather effects, and mouse parallax.

## Controls

### Calendar & Events
- **Click:** Select a day
- **Double-click a day / `Enter`:** Add an event
- **Double-click an event:** Edit an event
- **Click `×` / `Delete`:** Remove an event
- **Scroll wheel / `PageUp` / `PageDown` / `‹` / `›`:** Switch months
- **Arrow keys:** Move selection across days
- **`Home` / Today:** Jump back to today
- **`Esc`:** Return focus to the grid

### Seasonal Scene
- **Left-click:** Cycle lighting modes (*Storybook*, *Live time*, *Dawn*, *Day*, *Sunset*, *Night*)
- **Right-click:** Toggle rain (including lightning flashes)
- **Move cursor:** Shift parallax layers

## Tech Stack

- **Language & UI:** Java (JDK 8+), Swing, Java 2D (`Graphics2D`, `Timer`, custom painting)
- **Date & Storage APIs:** `java.time` (`LocalDate`, `LocalTime`, `YearMonth`), `java.nio.file` (UTF-8 TSV persistence)
- **Typography:** System sans-serif and serif fallbacks

## Run

```bash
javac Calendar.java
java Calendar
