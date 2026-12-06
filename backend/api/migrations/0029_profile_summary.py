from django.db import migrations, models


class Migration(migrations.Migration):

    dependencies = [
        ('api', '0028_post_photo_files'),
    ]

    operations = [
        migrations.AddField(
            model_name='profile',
            name='show_activity_summary',
            field=models.BooleanField(default=True),
        ),
    ]
