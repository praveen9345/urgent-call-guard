import pathlib, unittest
ROOT = pathlib.Path(__file__).resolve().parents[2]
MIRROR = "maven-central.storage-download.googleapis.com/maven2"
class MavenMirrorTest(unittest.TestCase):
    def test_gradle_repos_mirror_first(self):
        s = (ROOT/"settings.gradle.kts").read_text()
        self.assertEqual(s.count(MIRROR), 2)
        self.assertLess(s.index(MIRROR), s.index("\n    mavenCentral()"))
    def test_robolectric_runtime_mirror(self):
        s = (ROOT/"androidApp/build.gradle.kts").read_text()
        self.assertIn("robolectric.dependency.repo.url", s)
        self.assertIn(MIRROR, s)
if __name__ == "__main__":
    unittest.main()
