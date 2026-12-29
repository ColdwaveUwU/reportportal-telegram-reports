package com.epam.reportportal.extension.telegram;

import com.epam.ta.reportportal.dao.IntegrationTypeRepository;
import com.epam.ta.reportportal.dao.LaunchRepository;
import com.epam.ta.reportportal.dao.ProjectRepository;
import com.epam.ta.reportportal.dao.TestItemRepository;
import com.epam.ta.reportportal.dao.UserRepository;
import jakarta.persistence.EntityManagerFactory;
import javax.sql.DataSource;
import org.jasypt.encryption.pbe.StandardPBEStringEncryptor;
import org.springframework.context.ApplicationContext;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * The beans of ReportPortal that the plugin uses.
 *
 * @param encryptor the one for the passwords of integrations. ReportPortal has two with the same key, and this is the
 *                  stronger one
 */
record ReportPortalBeans(IntegrationTypeRepository integrationTypes, TestItemRepository testItems, LaunchRepository launches,
                         ProjectRepository projects, UserRepository users, StandardPBEStringEncryptor encryptor,
                         PlatformTransactionManager transactionManager, EntityManagerFactory entityManagerFactory,
                         DataSource dataSource, ApplicationContext context) {

}
