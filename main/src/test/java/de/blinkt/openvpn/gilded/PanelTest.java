// GPLv2. See doc/LICENSE.txt.
package de.blinkt.openvpn.gilded;

import de.blinkt.openvpn.R;
import de.blinkt.openvpn.VpnProfile;
import de.blinkt.openvpn.core.ConfigParser;
import java.io.InputStreamReader;
import java.util.zip.ZipFile;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=27)
public class PanelTest {
    @Test public void endpoint() throws Exception {
        assertEquals("https://example.org/panel",PanelConfig.validate("https://example.org/panel/"));
        for (String bad : new String[]{"http://example.org","https://user@example.org","https://example.org?q","https://example.org#frag"}) {
            try {
                PanelConfig.validate(bad);
                fail("Accepted "+bad);
            } catch (IllegalArgumentException expected) { }
        }
    }

    @Test public void providerArchive() throws Exception {
        String file = System.getenv("VPNBOOK_ZIP");
        org.junit.Assume.assumeNotNull(file);
        try (ZipFile zip = new ZipFile(file)) {
            int count=0;
            var entries=zip.entries();
            while (entries.hasMoreElements()) {
                var entry=entries.nextElement();
                if (!entry.getName().endsWith(".ovpn")) continue;
                ConfigParser parser=new ConfigParser();
                try (var reader=new InputStreamReader(zip.getInputStream(entry))) {
                    parser.parseConfig(reader);
                }
                VpnProfile profile=parser.convertProfile();
                profile.mUsername="vpnbook";
                profile.mPassword="fixture";
                assertEquals(entry.getName(),R.string.no_error_found,profile.checkProfile(RuntimeEnvironment.getApplication(),false));
                assertTrue(profile.getConfigFile(RuntimeEnvironment.getApplication(),false).contains("auth-user-pass"));
                count++;
            }
            assertTrue(count>0);
        }
    }
}
