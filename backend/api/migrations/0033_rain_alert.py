from django.db import migrations, models


class Migration(migrations.Migration):

    dependencies = [
        ('api', '0032_weekly_report'),
    ]

    operations = [
        migrations.AddField(
            model_name='runninggroup',
            name='rain_alert_sent_at',
            field=models.DateTimeField(blank=True, null=True),
        ),
    ]
