-- Versions utilisées (src/stats.ts), à passer une seule fois après stats.sql :
-- npx wrangler d1 execute aloria-cosmetics --remote --file stats-versions.sql
-- Dernières versions vues pour chaque joueur (launcher 0.3.3 et plus)
ALTER TABLE players ADD COLUMN app TEXT;
ALTER TABLE players ADD COLUMN os TEXT;
ALTER TABLE players ADD COLUMN game TEXT;
ALTER TABLE players ADD COLUMN loader TEXT;

-- Temps de jeu total par version du jeu et chargeur de mods, sans joueur
CREATE TABLE IF NOT EXISTS played (
  game TEXT NOT NULL,
  loader TEXT NOT NULL,
  seconds INTEGER NOT NULL DEFAULT 0,
  PRIMARY KEY (game, loader)
);
