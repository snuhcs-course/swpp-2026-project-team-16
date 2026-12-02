from django.test import SimpleTestCase, TestCase

from backend.database import harden


class HealthCheckTests(TestCase):
    def test_answers_without_touching_the_database(self):
        with self.assertNumQueries(0):
            response = self.client.get("/healthz")

        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.content, b"ok")


class DatabaseHardeningTests(SimpleTestCase):
    def test_postgres_gets_timeouts_keepalives_and_health_checks(self):
        database = harden({
            "ENGINE": "django.db.backends.postgresql",
            "NAME": "runtime",
            "CONN_MAX_AGE": 600,
            "OPTIONS": {"sslmode": "require"},
        })

        options = database["OPTIONS"]
        self.assertEqual(options["sslmode"], "require")
        self.assertEqual(options["connect_timeout"], 10)
        self.assertEqual(options["keepalives"], 1)
        self.assertIn("statement_timeout=30000", options["options"])
        self.assertIn("idle_in_transaction_session_timeout=60000", options["options"])
        self.assertTrue(database["CONN_HEALTH_CHECKS"])
        self.assertEqual(database["CONN_MAX_AGE"], 600)

    def test_sqlite_is_left_alone(self):
        database = {"ENGINE": "django.db.backends.sqlite3", "NAME": "db.sqlite3"}

        self.assertEqual(harden(database), database)
