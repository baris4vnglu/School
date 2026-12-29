package com.zerosoft.zeroradar.car;

import static org.junit.Assert.*;

import androidx.car.app.CarContext;
import androidx.car.app.model.Distance;
import androidx.car.app.navigation.model.NavigationTemplate;
import androidx.car.app.navigation.model.RoutingInfo;
import androidx.car.app.testing.TestCarContext;
import androidx.test.core.app.ApplicationProvider;
import com.zerosoft.zeroradar.DriveService;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

/** Android Auto şablonunun kuralları build() sırasında denetlenir; bozuk şablon arabada uygulamayı kapatır. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = android.app.Application.class)
public class ZiroCarScreenTest {
    private final TestCarContext car = TestCarContext.createCarContext(ApplicationProvider.getApplicationContext());

    /** Gerçek arabada bağlantı kurulurken gelen sürüm bilgisi. */
    @Before public void connect() {
        ReflectionHelpers.setField(CarContext.class, car, "mCarAppApiLevel", 5);
    }

    @After public void stop() {
        ReflectionHelpers.setStaticField(DriveService.class, "instance", null);
        DriveService.setRoute(null);
    }

    @Test public void plainMapWithoutRoute() {
        NavigationTemplate t = (NavigationTemplate) new ZiroCarScreen(car).onGetTemplate();
        assertNull(t.getNavigationInfo());
        assertEquals(1, t.getActionStrip().getActions().size());
    }

    @Test public void showsTurnAndArrival() throws Exception {
        RouteTrack r = CarViewTest.route();
        DriveService s = new DriveService();
        ReflectionHelpers.setStaticField(DriveService.class, "instance", s);
        ReflectionHelpers.setStaticField(DriveService.class, "lastFix",
                new com.zerosoft.zeroradar.ZiroEngine.Fix(CarViewTest.LAT, CarViewTest.LNG, 0.0, 90.0, 0));
        ReflectionHelpers.setStaticField(DriveService.class, "lastFixAt", android.os.SystemClock.elapsedRealtime());
        DriveService.setRoute(r);
        NavigationTemplate t = (NavigationTemplate) new ZiroCarScreen(car).onGetTemplate();
        RoutingInfo info = (RoutingInfo) t.getNavigationInfo();
        assertEquals("Sola dönün.", info.getCurrentStep().getCue().toString());
        assertEquals(400, info.getCurrentDistance().getDisplayDistance(), 10);
        assertEquals(140, t.getDestinationTravelEstimate().getRemainingTimeSeconds(), 2);
        assertEquals(2, t.getActionStrip().getActions().size());
    }

    @Test public void roundsDistance() {
        assertEquals(Distance.UNIT_KILOMETERS_P1, ZiroCarScreen.distance(1840).getDisplayUnit());
        assertEquals(1.8, ZiroCarScreen.distance(1840).getDisplayDistance(), 0.001);
        assertEquals(350, ZiroCarScreen.distance(347).getDisplayDistance(), 0.001);
    }
}
