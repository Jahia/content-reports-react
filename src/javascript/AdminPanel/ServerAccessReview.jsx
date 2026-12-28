import React from 'react';
import {Header, LayoutContent} from '@jahia/moonstone';
import {useTranslation} from 'react-i18next';
import AccessReview from './reports/accessReview/AccessReview';
import styles from './AdminPanel.module.scss';

/** The access review of the whole server, in the administration. */
const ServerAccessReview = () => {
    const {t} = useTranslation('contentReportReact');

    return (
        <LayoutContent
            header={<Header title={t('menu.accessReview')}/>}
            content={(
                <div className={styles.pageContainer}>
                    <div className={styles.contentFullWidth}>
                        <AccessReview graphqlEndpoint={`${window.contextJsParameters?.contextPath || ''}/modules/graphql`}/>
                    </div>
                </div>
            )}
        />
    );
};

export default ServerAccessReview;
