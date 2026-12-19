package combatant.client.config.profile;

import combatant.client.config.ConfigObject;
import combatant.client.config.model.LoadResult;
import combatant.client.config.model.Reason;
import combatant.client.config.values.ConfigValue;
import combatant.client.config.values.ModeValue;
import combatant.client.config.values.StringValue;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

final class ConfigProfileApplierTest {

    private static ConfigValue<String> rejectingValue(String name, String initial) {
        return new ConfigValue<>(name, initial) {
            @Override
            public Object toJson() {
                return get();
            }

            @Override
            public LoadResult fromJson(Object json) {
                if ("bad".equals(json)) return LoadResult.invalid(Reason.of("test.invalid"));
                return json instanceof String s ? applyLoaded(s) : LoadResult.ignored();
            }
        };
    }

    private static ConfigProfileApplier.ApplyResult applyValuesToCounter(ConfigObject owner, ConfigProfileEntry entry)
            throws Exception {
        Class<?> counterType = Class.forName("combatant.client.config.profile.ConfigProfileApplier$ApplyCounter");
        var constructor = counterType.getDeclaredConstructor();
        constructor.setAccessible(true);
        Object counter = constructor.newInstance();
        Method applyValues = ConfigProfileApplier.class.getDeclaredMethod(
                "applyValues", ConfigObject.class, ConfigProfileEntry.class, counterType);
        applyValues.setAccessible(true);
        applyValues.invoke(new ConfigProfileApplier(), owner, entry, counter);
        Field missingValues = counterType.getDeclaredField("missingValues");
        Field rejectedValues = counterType.getDeclaredField("rejectedValues");
        Field preservedIntentValues = counterType.getDeclaredField("preservedIntentValues");
        missingValues.setAccessible(true);
        rejectedValues.setAccessible(true);
        preservedIntentValues.setAccessible(true);
        return new ConfigProfileApplier.ApplyResult(
                0,
                0,
                missingValues.getInt(counter),
                rejectedValues.getInt(counter),
                preservedIntentValues.getInt(counter));
    }

    @Test
    void rejectedDisposedAndPreservedIntentProfileValuesAreTrackedDistinctly() throws Exception {
        ConfigValue<String> reject = rejectingValue("reject", "default");
        StringValue intact = new StringValue("intact", "before");
        StringValue disposed = new StringValue("disposed", "stays");
        disposed.dispose();
        ModeValue dynamic = new ModeValue("dynamic", "dark", () -> List.of("dark"), s -> s);
        ConfigObject owner = () -> List.of(reject, intact, disposed, dynamic);
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("reject", "bad");
        values.put("intact", "after");
        values.put("disposed", "x");
        values.put("dynamic", "offline_choice");
        values.put("unknown", 5);
        ConfigProfileEntry entry = new ConfigProfileEntry("module:test", "Test", values);

        ConfigProfileApplier.ApplyResult result = applyValuesToCounter(owner, entry);

        assertEquals("default", reject.get());
        assertEquals("after", intact.get());
        assertEquals("offline_choice", dynamic.selectedId());
        assertEquals(1, result.missingValues());
        assertEquals(2, result.rejectedValues());
        assertEquals(1, result.preservedIntentValues());
    }

    @Test
    void deeplyNestedAddonOwnerIdsDoNotOverflowStack() throws Exception {
        Method resolveOwner = ConfigProfileApplier.class.getDeclaredMethod("resolveOwner", String.class);
        resolveOwner.setAccessible(true);
        String nested = "addon:a:".repeat(20_000);

        assertNull(resolveOwner.invoke(new ConfigProfileApplier(), nested));
    }
}
