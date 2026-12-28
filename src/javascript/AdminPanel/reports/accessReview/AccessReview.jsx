import React, {useCallback, useEffect, useRef, useState} from 'react';
import PropTypes from 'prop-types';
import {useTranslation} from 'react-i18next';
import {ACCESS_REVIEW_SETTINGS_QUERY} from '../../../graphql/accessReviewQueries';
import {postGraphql} from '../reportClient';
import UserView from './UserView';
import RoleView from './RoleView';
import TokenView from './TokenView';
import AccountView from './AccountView';
import styles from './AccessReview.module.scss';

const TABS = ['user', 'role', 'tokens', 'accounts'];
const PANEL_ID = 'content-reports-access-review-panel';
const tabId = tab => `content-reports-access-review-tab-${tab}`;

// The tab that each key opens, from the position of the current one
const KEYS = {
    ArrowRight: index => (index + 1) % TABS.length,
    ArrowLeft: index => (index + TABS.length - 1) % TABS.length,
    Home: () => 0,
    End: () => TABS.length - 1
};

const AccessReview = ({graphqlEndpoint}) => {
    const {t} = useTranslation('contentReportReact');
    const [tab, setTab] = useState(TABS[0]);
    const [settings, setSettings] = useState(null);
    const [error, setError] = useState(null);
    const tabButtons = useRef({});
    const executeQuery = useCallback((query, variables) => postGraphql(graphqlEndpoint, query, variables), [graphqlEndpoint]);

    useEffect(() => {
        let isCurrent = true;
        executeQuery(ACCESS_REVIEW_SETTINGS_QUERY)
            .then(data => isCurrent && setSettings(data.admin.contentReportsAccessReview))
            .catch(err => isCurrent && setError(err));
        return () => {
            isCurrent = false;
        };
    }, [executeQuery]);

    const handleKeyDown = event => {
        const move = KEYS[event.key];
        if (move) {
            event.preventDefault();
            const next = TABS[move(TABS.indexOf(tab))];
            setTab(next);
            tabButtons.current[next].focus();
        }
    };

    return (
        <section className={styles.container} aria-labelledby="content-reports-access-review-title">
            <h2 id="content-reports-access-review-title" className={styles.title}>{t('accessReview.title')}</h2>
            <p className={styles.description}>{t('accessReview.description')}</p>
            {error && <div className={styles.error} role="alert">{error.message}</div>}
            {!settings && !error && <p className={styles.status} role="status">{t('accessReview.loading')}</p>}
            {settings && (
                <>
                    <div className={styles.tabs} role="tablist" aria-label={t('accessReview.tabsLabel')} onKeyDown={handleKeyDown}>
                        {TABS.map(name => (
                            <button
                                key={name}
                                ref={button => {
                                    tabButtons.current[name] = button;
                                }}
                                type="button"
                                role="tab"
                                id={tabId(name)}
                                className={styles.tab}
                                aria-selected={name === tab}
                                aria-controls={PANEL_ID}
                                tabIndex={name === tab ? 0 : -1}
                                onClick={() => setTab(name)}
                            >
                                {t(`accessReview.tabs.${name}`)}
                            </button>
                        ))}
                    </div>
                    <div role="tabpanel" id={PANEL_ID} className={styles.panel} aria-labelledby={tabId(tab)}>
                        {tab === 'user' && <UserView executeQuery={executeQuery}/>}
                        {tab === 'role' && <RoleView executeQuery={executeQuery} roles={settings.roles}/>}
                        {tab === 'tokens' && <TokenView executeQuery={executeQuery} maxAgeDays={settings.tokenMaxAgeDays}/>}
                        {tab === 'accounts' && <AccountView executeQuery={executeQuery} unusedAfterDays={settings.unusedAfterDays}/>}
                    </div>
                </>
            )}
        </section>
    );
};

AccessReview.propTypes = {
    graphqlEndpoint: PropTypes.string.isRequired
};

export default AccessReview;
