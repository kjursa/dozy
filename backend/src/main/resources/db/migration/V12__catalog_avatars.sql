ALTER TABLE characters ADD COLUMN catalog_avatar_id TEXT CHECK (catalog_avatar_id IS NULL OR avatar_id IS NULL);

DROP TRIGGER version_character_update;

CREATE TRIGGER version_character_update AFTER UPDATE ON characters
WHEN (OLD.deleted = 0 OR NEW.deleted = 0) AND (
    OLD.id IS NOT NEW.id OR OLD.owner_id IS NOT NEW.owner_id OR OLD.name IS NOT NEW.name OR
    OLD.personality IS NOT NEW.personality OR OLD.appearance IS NOT NEW.appearance OR
    OLD.type IS NOT NEW.type OR OLD.avatar_id IS NOT NEW.avatar_id OR
    OLD.avatar_url IS NOT NEW.avatar_url OR OLD.catalog_avatar_id IS NOT NEW.catalog_avatar_id OR
    OLD.deleted IS NOT NEW.deleted
)
BEGIN
    INSERT INTO collection_etags(collection, owner_id) VALUES ('characters', OLD.owner_id)
    ON CONFLICT (collection, owner_id) DO UPDATE SET version = excluded.version;
    INSERT INTO collection_etags(collection, owner_id)
    SELECT 'characters', NEW.owner_id WHERE OLD.owner_id IS NOT NEW.owner_id
    ON CONFLICT (collection, owner_id) DO UPDATE SET version = excluded.version;
END;
