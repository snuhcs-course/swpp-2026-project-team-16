import django.db.models.deletion
from django.db import migrations, models


class Migration(migrations.Migration):

    dependencies = [
        ('api', '0024_merge_20261129_0143'),
    ]

    operations = [
        migrations.CreateModel(
            name='RouteLink',
            fields=[
                ('id', models.BigAutoField(auto_created=True, primary_key=True, serialize=False, verbose_name='ID')),
                ('token', models.CharField(max_length=16, unique=True)),
                ('created_at', models.DateTimeField(auto_now_add=True)),
                ('route', models.OneToOneField(on_delete=django.db.models.deletion.CASCADE, related_name='link', to='api.route')),
            ],
        ),
    ]
