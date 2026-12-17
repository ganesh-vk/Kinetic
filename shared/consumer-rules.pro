# Ktor's IntelliJ debug detector references JVM management classes that Android does not ship.
-dontwarn java.lang.management.ManagementFactory
-dontwarn java.lang.management.RuntimeMXBean
