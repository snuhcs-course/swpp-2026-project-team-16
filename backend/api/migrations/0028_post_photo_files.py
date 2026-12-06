import api.storage
from django.db import migrations, models


class Migration(migrations.Migration):

    dependencies = [
        ('api', '0027_merge_0026_anonymous_blocks_0026_post_photos'),
    ]

    operations = [
        migrations.AddField(
            model_name='postphoto',
            name='file',
            field=models.FileField(blank=True, storage=api.storage.photo_storage, upload_to='photos/'),
        ),
        migrations.AlterField(
            model_name='postphoto',
            name='content',
            field=models.BinaryField(blank=True, null=True),
        ),
    ]
