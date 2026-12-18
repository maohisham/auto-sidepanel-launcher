package com.glass.headunit;

import android.content.Context;

import androidx.media3.database.StandaloneDatabaseProvider;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.datasource.cache.CacheDataSource;
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor;
import androidx.media3.datasource.cache.SimpleCache;

import java.io.File;
import java.util.ArrayList;
import java.util.NavigableSet;

/**
 * The Quran audio kept on the unit. A surah is downloaded once while it plays; the next time it plays from here with
 * no data, and a dropout in a tunnel does not stop a surah already heard. Oldest-used files go first when the chosen size
 * is full. One cache for the whole app (the library allows only one per folder).
 */
final class QuranCache {

    private static SimpleCache cache;

    private QuranCache() { }

    private static synchronized SimpleCache get(Context ctx) {
        if (cache == null) {
            Context app = ctx.getApplicationContext();
            File dir = new File(app.getCacheDir(), "quran-audio");
            long max = QuranCacheSize.bytes(Settings.of(app).quranCacheMb());
            cache = new SimpleCache(dir, new LeastRecentlyUsedCacheEvictor(max), new StandaloneDatabaseProvider(app));
            Spike.log("quran: cache ready, " + QuranCacheSize.format(cache.getCacheSpace()) + " of " + QuranCacheSize.label(Settings.of(app).quranCacheMb()));
        }
        return cache;
    }

    /** Reads from the cache first and fills it from the network; if the cache itself fails, plays from the network. */
    static DataSource.Factory dataSourceFactory(Context ctx) {
        return new CacheDataSource.Factory()
                .setCache(get(ctx))
                .setUpstreamDataSourceFactory(new DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true))
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR);
    }

    /** Bytes kept now. */
    static long usedBytes(Context ctx) {
        try { return get(ctx).getCacheSpace(); } catch (RuntimeException e) { return 0; }
    }

    /** Removes everything kept. A surah that is playing keeps playing (it is read again from the network afterwards). */
    static void clear(Context ctx) {
        try {
            SimpleCache c = get(ctx);
            for (String key : new ArrayList<>(c.getKeys())) c.removeResource(key);
            Spike.log("quran: cache cleared");
        } catch (RuntimeException e) { Spike.log("quran: could not clear the cache (" + e.getClass().getSimpleName() + ")"); }
    }
}
