"""Run the harbor model JUnit tests from an existing offline Gradle cache, without a Gradle lock."""
import os
from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
src = root / 'app/src/main/java/org/lifetimer/app'
tests = root / 'app/src/test/java/org/lifetimer/app'
cache = Path(os.getenv('GRADLE_USER_HOME', Path.home() / '.gradle'))
lib = next(cache.glob('wrapper/dists/gradle-8.9-bin/*/gradle-8.9/lib'))
modules = cache / 'caches/modules-2/files-2.1'
jars = [next(modules.glob(pattern)) for pattern in ('junit/junit/4.13.2/*/*.jar',
        'org.hamcrest/hamcrest-core/1.3/*/*.jar', 'org.jetbrains.kotlinx/kotlinx-coroutines-core-jvm/1.7.3/*/*.jar')]
jars += [next(lib.glob('kotlin-stdlib-*.jar'))]
with tempfile.TemporaryDirectory() as output:
    cp = os.pathsep.join(map(str, [output, *jars]))
    subprocess.run(['javac', '-d', output, src / 'CalendarEngine.java'], check=True)
    classes = ['HarborTest', 'HomeMemoryTest', 'LakeSceneTest']
    subprocess.run(['java', '-cp', str(lib / '*'), 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
                    '-no-stdlib', '-no-reflect', '-classpath', cp, '-d', output + '/kt',
                    src / 'LakeScene.kt', src / 'HomeMemory.kt', src / 'HarborModel.kt',
                    *[tests / (name + '.kt') for name in classes]], check=True)
    subprocess.run(['java', '-cp', cp + os.pathsep + output + '/kt', 'org.junit.runner.JUnitCore',
                    *['org.lifetimer.app.' + name for name in classes]], check=True)
