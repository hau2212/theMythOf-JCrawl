package themythofcrawl;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.junit.jupiter.api.Tag;

/**
 * A test that says how long something may take. Beside three other JVMs it would measure them too, so the build runs these alone, one after
 * the other, when all others are done (task speedTest). V128StandardsTest finds a test that measures and does not say so.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Tag("speed")
public @interface Speed {
}
