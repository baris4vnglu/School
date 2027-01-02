package com.zerosoft.zeroradar.car;

import android.content.Context;

/** Karo deposu tektir: telefondaki rota hazırlığı ile araba ekranı aynı kopyayı kullanır. */
public final class CarMap {
    private static TileStore store;

    private CarMap() {}

    public static synchronized TileStore store(Context ctx) {
        if (store == null) store = new TileStore(ctx.getApplicationContext().getCacheDir());
        return store;
    }
}
