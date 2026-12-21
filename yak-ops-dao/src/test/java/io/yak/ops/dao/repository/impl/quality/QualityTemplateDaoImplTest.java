package io.yak.ops.dao.repository.impl.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.yak.ops.common.enums.DataQualityRuleType;
import io.yak.ops.dao.BaseDaoTest;
import io.yak.ops.dao.entity.QualityRuleTemplatePO;
import io.yak.ops.dao.entity.QualityTemplateFolderPO;
import io.yak.ops.dao.repository.quality.QualityRuleTemplateDao;
import io.yak.ops.dao.repository.quality.QualityTemplateFolderDao;

import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

class QualityTemplateDaoImplTest extends BaseDaoTest {

    @Autowired
    private QualityRuleTemplateDao qualityRuleTemplateDao;
    @Autowired
    private QualityTemplateFolderDao qualityTemplateFolderDao;

    @Test
    void persistsFoldersAndTemplatesWithProjectScopedQueries() {
        Date now = new Date();
        QualityTemplateFolderPO folder = new QualityTemplateFolderPO();
        folder.setProjectCode(1001L);
        folder.setParentId(0L);
        folder.setFolderName("完整性目录");
        folder.setSortOrder(1);
        folder.setCreatedBy("tester");
        folder.setCreateTime(now);
        folder.setUpdateTime(now);
        assertEquals(1, qualityTemplateFolderDao.insert(folder));
        assertNotNull(folder.getId());
        assertEquals(1L, qualityTemplateFolderDao.countByParentId(1001L, 0L));
        assertEquals("完整性目录",
                qualityTemplateFolderDao.queryByName(1001L, 0L, "完整性目录", null).getFolderName());
        assertNull(qualityTemplateFolderDao.queryByIdAndProjectCode(folder.getId(), 2002L));

        QualityRuleTemplatePO template = new QualityRuleTemplatePO();
        template.setProjectCode(1001L);
        template.setTemplateCode("CUSTOM_NON_NULL");
        template.setTemplateName("自定义非空率");
        template.setDescription("desc");
        template.setRuleType(DataQualityRuleType.COLUMN_NOT_NULL);
        template.setRuleScope(DataQualityRuleType.COLUMN_NOT_NULL.getScope());
        template.setQualityDimension("完整性");
        template.setParameterSchemaJson("{}");
        template.setBuiltin(false);
        template.setEnabled(true);
        template.setSortOrder(0);
        template.setFolderId(folder.getId());
        template.setCreatedBy("tester");
        template.setCreateTime(now);
        template.setUpdateTime(now);
        assertEquals(1, qualityRuleTemplateDao.insert(template));
        assertNotNull(template.getId());
        assertEquals(1L, qualityRuleTemplateDao.countByFolderId(1001L, folder.getId()));
        assertEquals("CUSTOM_NON_NULL",
                qualityRuleTemplateDao.queryByCode(1001L, "CUSTOM_NON_NULL").getTemplateCode());
        assertNull(qualityRuleTemplateDao.queryByIdAndProjectCode(template.getId(), 2002L));

        List<QualityRuleTemplatePO> list = qualityRuleTemplateDao.queryList(
                1001L, folder.getId(), "非空", true);
        assertEquals(1, list.size());
        assertEquals(1, qualityRuleTemplateDao.queryPage(
                new Page<QualityRuleTemplatePO>(1, 20), 1001L, folder.getId(), null, null).getTotal());
    }
}
