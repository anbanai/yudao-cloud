ALTER TABLE `member_level`
    ADD COLUMN `consumption_threshold` int DEFAULT NULL COMMENT '年度消费保级门槛，单位分' AFTER `experience`;
