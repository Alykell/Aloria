-- Statistiques privées (src/stats.ts), à passer une seule fois : npx wrangler d1 execute aloria-cosmetics --remote --file stats.sql
-- Première connexion (s) ; NULL = joueur d'avant le 2026-12-21
ALTER TABLE players ADD COLUMN first_seen INTEGER;

-- Temps de jeu par joueur et par jour (heure de Paris), effacé après 90 jours
CREATE TABLE IF NOT EXISTS daily (
  day TEXT NOT NULL,
  uuid TEXT NOT NULL,
  seconds INTEGER NOT NULL DEFAULT 0,
  PRIMARY KEY (day, uuid)
);
-- Totaux par jour : temps de jeu, joueurs différents, record de joueurs en même temps
CREATE TABLE IF NOT EXISTS days (
  day TEXT PRIMARY KEY,
  seconds INTEGER NOT NULL DEFAULT 0,
  players INTEGER NOT NULL DEFAULT 0,
  peak INTEGER NOT NULL DEFAULT 0
);
-- Temps de jeu total par heure de la semaine (0 = lundi)
CREATE TABLE IF NOT EXISTS rhythm (
  weekday INTEGER NOT NULL,
  hour INTEGER NOT NULL,
  seconds INTEGER NOT NULL DEFAULT 0,
  PRIMARY KEY (weekday, hour)
);
